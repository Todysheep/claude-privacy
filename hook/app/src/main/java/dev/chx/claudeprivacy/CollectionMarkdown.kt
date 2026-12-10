package dev.chx.claudeprivacy

import org.json.JSONObject
import java.time.Instant

internal fun collectionMarkdown(report: JSONObject): String = buildString {
    appendLine("# Claude 隐私诊断报表")
    appendLine()
    appendLine("生成时间：${Instant.now()}")
    appendLine()
    appendLine("记录保存在本机。报表不包含坐标、IP、设备标识、设置值、遥测摘要、令牌或聊天内容。")
    appendLine("保护状态表示 Hook 已安装，不代表真实设备上的全部采集路径已经验证；原生 syscall、直接 Binder 与服务端判定不在本报表保证范围内。")
    val sessions = report.getJSONArray("sessions")
    if (sessions.length() == 0) {
        appendLine(); appendLine("尚无 Claude 运行记录。请更新 Hook、重启 Claude 后刷新。")
    } else {
        appendLine(); appendLine("## 最近会话")
        for (i in 0 until sessions.length()) {
            val session = sessions.getJSONObject(i)
            appendLine("- 会话 ${session.getLong("id")} · Claude ${session.getString("version")} · ${session.getString("mode")} · ${Instant.ofEpochMilli(session.getLong("startedAt"))}")
        }
        appendLine(); appendLine("## 最近会话的保护安装状态")
        val checks = sessions.getJSONObject(0).getJSONObject("checks")
        for (name in checks.keys().asSequence().sorted()) appendLine("- $name: ${checks.getString(name)}")
    }
    appendLine(); appendLine("## 采集信号")
    appendLine(); appendLine("| 信号 | 会话 | 动作 | 基线 | 观察次数 | 元数据漂移 | 最近时间 |")
    appendLine("| --- | --- | --- | --- | --- | --- | --- |")
    val events = report.getJSONArray("events")
    for (i in 0 until events.length()) {
        val event = events.getJSONObject(i)
        appendLine("| ${event.getString("signal")} | ${event.getLong("session")} | ${event.getString("action")} | ${if (event.getBoolean("known")) "已知" else "未知摘要"} | ${event.getInt("observations")} | ${if (event.getBoolean("drift")) "变化" else "—"} | ${Instant.ofEpochMilli(event.getLong("lastSeen"))} |")
    }
    if (events.length() == 0) appendLine("| 尚无已记录的读取 | — | — | — | — | — | — |")
}
