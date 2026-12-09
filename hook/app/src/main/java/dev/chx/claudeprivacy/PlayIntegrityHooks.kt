package dev.chx.claudeprivacy

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Modifier

internal fun failedIntegrityTask(type: Class<*>, factoryType: Class<*>, accessor: String?): () -> Any {
    if (Modifier.isAbstract(factoryType.modifiers)) throw WireContractException("Play Integrity task factory is abstract")
    val constructor = factoryType.getDeclaredConstructor().apply { isAccessible = true }
    val task = accessor?.let { name ->
        factoryType.declaredMethods.singleOrNull {
            it.name == name && !Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == type
        }?.apply { isAccessible = true } ?: throw WireContractException("Play Integrity task accessor unavailable")
    }
    if (task == null && factoryType != type) throw WireContractException("Play Integrity task factory type mismatch")
    val fail = factoryType.declaredMethods.singleOrNull {
        !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
            it.parameterTypes.contentEquals(arrayOf(Exception::class.java))
    }?.apply { isAccessible = true } ?: throw WireContractException("Play Integrity task completion unavailable")
    return {
        val source = constructor.newInstance()
        fail.invoke(source, SecurityException("Play Integrity blocked by privacy settings"))
        if (task == null) source else task.invoke(source)
            ?: throw WireContractException("Play Integrity task accessor returned null")
    }
}

internal fun integrityParameterType(descriptor: String, loader: ClassLoader): Class<*> =
    when (descriptor) {
        "Z" -> java.lang.Boolean.TYPE
        "B" -> java.lang.Byte.TYPE
        "C" -> java.lang.Character.TYPE
        "S" -> java.lang.Short.TYPE
        "I" -> Integer.TYPE
        "J" -> java.lang.Long.TYPE
        "F" -> java.lang.Float.TYPE
        "D" -> java.lang.Double.TYPE
        else -> Class.forName(descriptor.removeSurrounding("L", ";").replace('/', '.'), false, loader)
    }

internal fun installPlayIntegrityHooks(
    loader: ClassLoader, calls: Map<IntegrityCall, IntegrityMethod>,
    onFailure: (WireContractException) -> Unit,
) {
    for ((call, target) in calls) {
        val type = Class.forName(target.owner, false, loader)
        val parameters = target.parameters.map { integrityParameterType(it, loader) }
        val method = type.getDeclaredMethod(target.name, *parameters.toTypedArray())
        val suppress: (Any) -> Any? = if (call == IntegrityCall.STANDARD) {
            // Complete the queued request before skipping its Binder send, so callers receive a failure immediately.
            val field = type.declaredFields.singleOrNull { field ->
                !Modifier.isStatic(field.modifiers) && field.type.declaredMethods.any {
                    it.returnType == Boolean::class.javaPrimitiveType && it.parameterTypes.contentEquals(arrayOf(Exception::class.java))
                }
            }?.apply { isAccessible = true } ?: throw WireContractException("Play Integrity pending task unavailable")
            val fail = field.type.declaredMethods.single {
                it.returnType == Boolean::class.javaPrimitiveType && it.parameterTypes.contentEquals(arrayOf(Exception::class.java))
            }.apply { isAccessible = true }
            val block: (Any) -> Any? = { owner ->
                fail.invoke(field.get(owner), SecurityException("Play Integrity blocked by privacy settings"))
                null
            }
            block
        } else {
            val factory = target.taskFactory ?: throw WireContractException("Play Integrity task factory missing")
            val failed = failedIntegrityTask(method.returnType, Class.forName(factory.owner, false, loader), factory.accessor)
            val block: (Any) -> Any? = { failed() }
            block
        }
        XposedBridge.hookMethod(method, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    param.result = suppress(param.thisObject)
                    DiagnosticEvents.record("play_integrity_blocked", "api=${call.name}")
                } catch (_: Throwable) {
                    val failure = WireContractException("Play Integrity request suppression failed: ${call.name}")
                    onFailure(failure)
                    param.throwable = failure
                }
            }
        })
        DiagnosticEvents.record("play_integrity_installed", "api=${call.name}")
    }
}
