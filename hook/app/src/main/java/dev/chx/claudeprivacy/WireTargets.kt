package dev.chx.claudeprivacy

import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import java.io.File
import java.util.zip.ZipFile

internal enum class WireTarget(val markers: Set<String>) {
    DEVICE(setOf("com.anthropic.claude.sift.AndroidDeviceProperties", "android_id", "evidence_files_present")),
    STATE(setOf("com.anthropic.claude.sift.AndroidAppState", "battery_level", "network_addresses")),
    PLAID(setOf("com.plaid.internal.networking.model.DeviceMetadata", "screen_width", "screen_height")),
    CCT(setOf("eventTimeMs", "eventUptimeMs", "networkConnectionInfo")),
}

internal enum class IntegrityCall(val marker: String) {
    CLASSIC("requestIntegrityToken(%s)"),
    PREPARE("warmUpIntegrityToken(%s)"),
    STANDARD("requestExpressIntegrityToken(%s, %s, %s)");

    fun matches(method: Method) = method.accessFlags and 0x8 == 0 &&
        !method.name.startsWith("<") &&
        if (this == STANDARD) method.parameterTypes.isEmpty() && method.returnType == "V"
        else method.returnType.startsWith("L")
}

internal data class IntegrityTaskFactory(val owner: String, val accessor: String?)
internal data class IntegrityMethod(
    val owner: String, val name: String, val parameters: List<String>, val taskFactory: IntegrityTaskFactory?,
)
internal data class AnalyticsHeaderMethod(val owner: String, val name: String)
internal data class PrivacyTargets(
    val wire: Map<WireTarget, String>,
    val deviceReportConfig: String?,
    val integrityCalls: Map<IntegrityCall, IntegrityMethod>,
    val integrityCarriers: Map<String, Set<String>>,
    val analyticsHeader: AnalyticsHeaderMethod?,
)

private fun dexStrings(method: Method): Set<String> = (method.implementation?.instructions?.asSequence() ?: emptySequence())
    .filterIsInstance<ReferenceInstruction>().mapNotNull { (it.reference as? StringReference)?.string }.toSet()

private fun integrityMethod(owner: String, method: Method, call: IntegrityCall, taskFactories: Set<String>): IntegrityMethod {
    fun className(type: String) = type.removeSurrounding("L", ";").replace('/', '.')
    val factory = if (call == IntegrityCall.STANDARD) null
    // Verified older APKs expose a constructible Task; SDK 1.6 exposes an abstract Task through a source.
    else if (method.returnType in taskFactories) IntegrityTaskFactory(className(method.returnType), null)
    else {
        val instructions = checkNotNull(method.implementation).instructions.toList()
        val constructed = instructions.filter { it.opcode == Opcode.NEW_INSTANCE }
            .filterIsInstance<ReferenceInstruction>().mapNotNull { (it.reference as? TypeReference)?.type }.toSet()
        val sources = instructions.filter { it.opcode == Opcode.INVOKE_VIRTUAL || it.opcode == Opcode.INVOKE_VIRTUAL_RANGE }
            .filterIsInstance<ReferenceInstruction>().mapNotNull { it.reference as? MethodReference }
            .filter { it.definingClass in constructed && it.definingClass in taskFactories &&
                it.parameterTypes.isEmpty() && it.returnType == method.returnType }
            .map { IntegrityTaskFactory(className(it.definingClass), it.name) }.toSet()
        if (sources.size != 1) throw WireContractException("Play Integrity task factory missing or ambiguous")
        sources.single()
    }
    return IntegrityMethod(owner, method.name, method.parameterTypes.map(CharSequence::toString), factory)
}

internal fun findPrivacyTargets(apks: List<File>, required: Set<WireTarget>, blockIntegrity: Boolean = false): PrivacyTargets {
    val matches = required.associateWith { mutableSetOf<String>() }
    val reportProtocol = "com.anthropic.claude.devicereport.DeviceReportConfig"
    val reportMarkers = setOf(reportProtocol, "sign_up", "sign_in", "purchase")
    val reportConfigs = mutableSetOf<String>()
    val integrityCalls = if (blockIntegrity) IntegrityCall.entries.associateWith { mutableSetOf<Pair<String, Method>>() } else emptyMap()
    val taskFactories = mutableSetOf<String>()
    val integrityCarriers = mutableMapOf<String, Set<String>>()
    val analyticsHeaders = mutableSetOf<AnalyticsHeaderMethod>()
    for (apk in apks.distinct()) ZipFile(apk).use { zip ->
        for (entry in zip.entries()) {
            if (!entry.name.matches(Regex("classes\\d*\\.dex"))) continue
            val dex = zip.getInputStream(entry).use { DexBackedDexFile(null, it.readBytes()) }
            val scanAnalytics = dex.stringReferences.any { it.string == CLIENT_ANALYTICS_HEADER }
            for (type in dex.classes) {
                val methods = type.methods.toList()
                if (blockIntegrity && type.accessFlags and 0x400 == 0 &&
                    methods.any { it.name == "<init>" && it.parameterTypes.isEmpty() } &&
                    methods.count { it.accessFlags and 0x8 == 0 && it.returnType == "V" &&
                        it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Exception;") } == 1
                ) taskFactories.add(type.type)
                val name = type.type.removeSurrounding("L", ";").replace('/', '.')
                val serializer = methods.any { it.name == "getDescriptor" && it.parameterTypes.isEmpty() }
                val strings = methods.asSequence().filter {
                    it.name == "<clinit>" || (serializer && it.name in setOf("<init>", "getDescriptor"))
                }.flatMap { dexStrings(it).asSequence() }.toSet()
                for (target in required) if (strings.containsAll(target.markers)) {
                    matches.getValue(target).add(name)
                }
                if (reportProtocol in strings) {
                    if (!strings.containsAll(reportMarkers)) throw WireContractException("Device report configuration schema changed")
                    reportConfigs.add(name)
                }
                if (blockIntegrity) {
                    val tokenKeys = strings.intersect(setOf("play_integrity_token", "play_integrity_standard_token"))
                    if (tokenKeys.isNotEmpty() && strings.any { it.startsWith("com.anthropic.claude.api.") } &&
                        methods.any { it.returnType == "V" && it.parameterTypes.map(CharSequence::toString).let { parameters ->
                            parameters.size == 2 && parameters[1] == "Ljava/lang/Object;"
                        } }
                    ) integrityCarriers[name] = tokenKeys
                }
                for (method in methods) {
                    val candidates = if (blockIntegrity) IntegrityCall.entries.filter { it.matches(method) } else emptyList()
                    if (!scanAnalytics && candidates.isEmpty()) continue
                    val literals = dexStrings(method)
                    if (CLIENT_ANALYTICS_HEADER in literals) {
                        val setters = method.implementation!!.instructions.asSequence()
                            .filter { it.opcode == Opcode.INVOKE_VIRTUAL || it.opcode == Opcode.INVOKE_VIRTUAL_RANGE }
                            .filterIsInstance<ReferenceInstruction>().mapNotNull { it.reference as? MethodReference }
                            .filter { it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) ==
                                listOf("Ljava/lang/String;", "Ljava/lang/String;") }
                            .map { AnalyticsHeaderMethod(it.definingClass.removeSurrounding("L", ";").replace('/', '.'), it.name) }
                            .toSet()
                        if (setters.size != 1) throw WireContractException("Client analytics header interface changed")
                        analyticsHeaders.add(setters.single())
                    }
                    if (blockIntegrity) {
                        for (call in candidates) if (call.marker in literals) {
                            integrityCalls.getValue(call).add(name to method)
                        }
                    }
                }
            }
        }
    }
    val wire = matches.mapValues { (target, names) ->
        if (names.isEmpty()) throw WireContractException("Required privacy interface missing: ${target.name}")
        if (names.size > 1) throw WireContractException("Ambiguous privacy interface: ${target.name}")
        names.single()
    }
    if (reportConfigs.size > 1) throw WireContractException("Ambiguous device report configuration")
    val calls = integrityCalls.mapValues { (call, candidates) ->
        if (candidates.size != 1) throw WireContractException("Play Integrity interface missing or ambiguous: ${call.name}")
        val (owner, method) = candidates.single()
        integrityMethod(owner, method, call, taskFactories)
    }
    if (blockIntegrity && integrityCarriers.isEmpty()) throw WireContractException("Play Integrity token carriers missing")
    if (analyticsHeaders.size > 1) throw WireContractException("Ambiguous client analytics header interface")
    return PrivacyTargets(wire, reportConfigs.singleOrNull(), calls, integrityCarriers, analyticsHeaders.singleOrNull())
}
