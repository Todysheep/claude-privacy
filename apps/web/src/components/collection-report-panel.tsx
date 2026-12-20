import { ScrollText } from "lucide-react";
import { useState } from "react";

import { Button } from "@claude-privacy/ui/components/button";
import { Switch } from "@claude-privacy/ui/components/switch";

import {
  collectionSignalLabel,
  protectionCheckLabels,
  type CollectionReport,
  type ProtectionCheck,
} from "#src/collection-report.ts";
import { exportCollectionReport, readCollectionReport } from "#src/module-bridge.ts";
import type { PrivacyConfig } from "#src/privacy-config.ts";

interface Props {
  config: PrivacyConfig;
  disabled: boolean;
  hookReady: boolean;
  onSave: (next: PrivacyConfig) => Promise<boolean>;
}
const actions = { observed: "已观察", trusted: "已信任", blocked: "已熔断", protected: "已保护" };

export function CollectionReportPanel({ config, disabled, hookReady, onSave }: Props) {
  const [report, setReport] = useState<CollectionReport | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [unknownOnly, setUnknownOnly] = useState(false);
  const preview = import.meta.env.DEV && !("ksu" in globalThis);
  async function refresh(clear = false) {
    setBusy(true);
    setError("");
    try {
      setReport(await readCollectionReport(clear));
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "台账读取失败，请重试。");
    } finally {
      setBusy(false);
    }
  }
  async function exportReport() {
    setBusy(true);
    setError("");
    try {
      await exportCollectionReport();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "报表导出失败，请重试。");
    } finally {
      setBusy(false);
    }
  }
  async function trust(signal: string, remove: boolean) {
    setError("");
    try {
      const previous = config.claudeProtection;
      const trustedSignals = remove
        ? previous.trustedSignals.filter((entry) => entry !== signal)
        : [...new Set([...previous.trustedSignals, signal])];
      if (trustedSignals.length > 128)
        throw new Error("最多信任 128 个信号，请先撤销不再需要的条目。");
      if (!(await onSave({ ...config, claudeProtection: { ...previous, trustedSignals } })))
        throw new Error("信任设置未保存，请重试。");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "信任设置保存失败");
    }
  }
  const events = report?.events.filter((event) => !unknownOnly || !event.known) ?? [];
  const session = report?.sessions[0];
  return (
    <section
      aria-labelledby="collection-report-title"
      id="ledger"
      tabIndex={-1}
      className="manager-card grid gap-4"
    >
      <div className="grid gap-2">
        <h2 id="collection-report-title" className="text-base font-semibold tracking-tight">
          <ScrollText aria-hidden="true" /> 目标视角与台账
        </h2>
        <p className="text-muted-foreground text-sm leading-relaxed">
          查看 Claude 实际触发的采集信号与元数据变化。保护状态只表示 Hook
          已安装，不代表所有采集路径都已验证。
        </p>
      </div>
      <div className="flex flex-wrap gap-2">
        <Button
          size="sm"
          variant="outline"
          disabled={disabled || busy || (!hookReady && !preview)}
          onClick={() => void refresh()}
        >
          {busy ? "正在处理…" : "刷新 Claude 台账"}
        </Button>
        <Button
          size="sm"
          variant="outline"
          disabled={disabled || busy || !hookReady}
          onClick={() => void exportReport()}
        >
          导出 Markdown 报表
        </Button>
        {report && (
          <Button
            size="sm"
            variant="ghost"
            disabled={disabled || busy}
            onClick={() => {
              if (window.confirm("清除已记录的采集信号？会话信息和保护配置会保留。"))
                void refresh(true);
            }}
          >
            清除记录
          </Button>
        )}
      </div>
      {preview ? (
        <p className="text-muted-foreground text-sm">
          浏览器预览无法读取原生台账，请在手机模块 WebUI 中查看。
        </p>
      ) : !hookReady ? (
        <p className="text-muted-foreground text-sm">请先更新 Hook，再重启 Claude 并刷新台账。</p>
      ) : !report ? (
        <p className="text-muted-foreground text-sm">点击刷新，读取保存在手机上的历史台账。</p>
      ) : null}
      {error && (
        <p role="alert" className="text-destructive break-words text-sm">
          {error}
          {report ? " 当前仍显示上一次读取的记录。" : ""}
        </p>
      )}
      {report && !session && (
        <p role="status" className="text-muted-foreground text-sm">
          尚无 Claude 运行记录，请重启 Claude 后刷新。
        </p>
      )}
      {session && (
        <div className="grid gap-3">
          <p className="text-sm">
            最近记录：Claude {session.version} · {new Date(session.startedAt).toLocaleString()} ·{" "}
            {report?.sessions.length} 次进程会话
          </p>
          <dl className="grid grid-cols-2 gap-x-6 gap-y-2 text-sm">
            {Object.entries(session.checks).map(([key, state]) => (
              <div key={key} className="flex flex-wrap justify-between gap-x-2 gap-y-0.5">
                <dt className="text-muted-foreground">
                  {protectionCheckLabels[key as ProtectionCheck]}
                </dt>
                <dd>{state === "installed" ? "已安装" : "关闭"}</dd>
              </div>
            ))}
          </dl>
          <p className="text-muted-foreground text-sm">
            以下是历史记录，保存新配置后需重启 Claude
            才会产生新会话。元数据“变化”表示摘要不同，不代表已确认泄露。
          </p>
        </div>
      )}
      {report && (
        <>
          <div className="flex items-center justify-between gap-3">
            <label htmlFor="unknown-signals" className="text-sm font-medium">
              只看未知信号
            </label>
            <Switch id="unknown-signals" checked={unknownOnly} onCheckedChange={setUnknownOnly} />
          </div>
          {events.length === 0 ? (
            <p role="status" className="text-muted-foreground text-sm">
              {unknownOnly ? "没有未知信号记录。" : "尚无采集信号记录。"}
            </p>
          ) : (
            <ul className="divide-border divide-y" aria-label="采集信号记录">
              {events.map((event) => {
                const trusted = config.claudeProtection.trustedSignals.includes(event.signal);
                return (
                  <li
                    key={`${event.session}-${event.signal}-${event.action}`}
                    className="grid gap-2 py-3"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <code className="min-w-0 break-all text-xs">
                        {collectionSignalLabel(event.signal)}
                      </code>
                      <span
                        className={
                          event.action === "blocked"
                            ? "text-destructive text-xs"
                            : "text-muted-foreground text-xs"
                        }
                      >
                        {actions[event.action]}
                        {event.drift ? " · 元数据变化" : ""}
                      </span>
                    </div>
                    <p className="text-muted-foreground text-xs">
                      {event.known ? "已知信号" : "未知名称摘要"} · 会话 {event.session} · 记录{" "}
                      {event.observations} 次 · {new Date(event.lastSeen).toLocaleString()}
                    </p>
                    {!event.known && (
                      <Button
                        size="sm"
                        variant="outline"
                        className="justify-self-start"
                        disabled={disabled || busy}
                        onClick={() => void trust(event.signal, trusted)}
                      >
                        {trusted ? "撤销信任" : "信任此信号"}
                      </Button>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
        </>
      )}
      {config.claudeProtection.trustedSignals.length > 0 && (
        <details className="text-sm">
          <summary className="cursor-pointer font-medium">
            已信任 {config.claudeProtection.trustedSignals.length} 个信号
          </summary>
          <ul className="mt-3 grid gap-2">
            {config.claudeProtection.trustedSignals.map((signal) => (
              <li key={signal} className="flex items-center justify-between gap-3">
                <code className="min-w-0 break-all text-xs">{signal}</code>
                <Button
                  size="sm"
                  variant="ghost"
                  disabled={disabled || busy}
                  onClick={() => void trust(signal, true)}
                >
                  撤销信任
                </Button>
              </li>
            ))}
          </ul>
        </details>
      )}
    </section>
  );
}
