import { ShieldCheck } from "lucide-react";
import { lazy, Suspense, useState } from "react";

import { Button } from "@claude-privacy/ui/components/button";
import { Input } from "@claude-privacy/ui/components/input";
import { Switch } from "@claude-privacy/ui/components/switch";

import { mergeClaudeDraft, regionPresets, type ClaudeProtection } from "#src/claude-protection.ts";
import { CollectionReportPanel } from "#src/components/collection-report-panel.tsx";
import { parseConfig, type PrivacyConfig } from "#src/privacy-config.ts";

const LocationPicker = lazy(() => import("#src/atlas/location-picker.tsx"));

interface Props {
  config: PrivacyConfig;
  disabled: boolean;
  hookReady: boolean;
  onSave: (next: PrivacyConfig) => Promise<boolean>;
}
const selectClass =
  "border-input bg-background focus-visible:ring-ring min-h-10 w-full rounded-md border px-3 text-sm outline-none focus-visible:ring-2";
const accessControls = [
  [
    "backgroundCalendar",
    "限制后台日历",
    "后台或锁屏时，系统日历查询返回空结果。其他文件和日历写入不受此项限制。",
  ],
  ["backgroundClipboard", "限制后台剪贴板", "后台或锁屏时隐藏剪贴板内容和描述，前台粘贴不受影响。"],
  [
    "backgroundLocation",
    "隐藏后台坐标",
    "后台或锁屏时，经纬度返回 (0, 0)，优先于模拟定位。小组件可能显示错误地点。",
  ],
  [
    "lockedAudio",
    "锁屏静音",
    "锁屏时将 Java 录音数据静音。不影响原生录音，也无法撤回已发出的指令。",
  ],
] as const;
const toggles = [
  [
    "nearby",
    "隐藏 Wi-Fi 与蓝牙",
    "隐藏扫描、配对和连接信息，限制读取 Wi-Fi 开关、频段、无线标准和信号强度。Claude 可能显示 Wi-Fi 已关闭，手机联网不变。",
  ],
  ["sensors", "限制传感器", "不返回传感器列表或实时采样，可能影响依赖传感器的功能。"],
  ["vpn", "隐藏 VPN 视图", "调整 Android 网络 API 的 VPN 标记与隧道接口列表；不改变实际路由。"],
  ["deviceTools", "保护设备诊断采集", "隐藏应用列表与使用情况，返回正常热状态；不改变实际权限。"],
] as const;

export function ClaudeProtectionPanel({ config, disabled, hookReady, onSave }: Props) {
  const [draft, setDraft] = useState(config);
  const [saved, setSaved] = useState(config);
  const [hostInput, setHostInput] = useState<string | null>(null);
  const [preset, setPreset] = useState("");
  const [error, setError] = useState("");
  // Other sections save independently; retain this form's edits and accept their saved fields.
  if (saved !== config) {
    const next = mergeClaudeDraft(draft, saved, config);
    setSaved(config);
    setDraft(next);
    if (JSON.stringify(next) === JSON.stringify(config)) {
      setPreset("");
      setError("");
    }
  }
  const protection = draft.claudeProtection;
  const hosts = hostInput ?? protection.lanExceptions.join(", ");
  const dirty =
    JSON.stringify(draft) !== JSON.stringify(config) ||
    (protection.isolateLan && hosts !== config.claudeProtection.lanExceptions.join(", "));
  function update(next: Partial<ClaudeProtection>) {
    setDraft({ ...draft, claudeProtection: { ...protection, ...next } });
    setError("");
  }
  function renderControls(controls: typeof accessControls | typeof toggles) {
    return controls.map(([key, label, description]) => (
      <div key={key} className="flex items-start justify-between gap-4 py-3">
        <div className="grid gap-1.5">
          <label htmlFor={`claude-${key}`} className="text-sm font-medium">
            {label}
          </label>
          <p className="text-muted-foreground text-sm leading-relaxed text-balance">
            {description}
          </p>
        </div>
        <Switch
          id={`claude-${key}`}
          className="mt-0.5 shrink-0"
          checked={protection[key]}
          disabled={disabled}
          onCheckedChange={(checked) => update({ [key]: checked })}
        />
      </div>
    ));
  }

  async function submit() {
    try {
      const lanExceptions = !protection.isolateLan
        ? protection.lanExceptions
        : hosts.trim()
          ? hosts
              .trim()
              .split(/[,，\s]+/)
              .filter(Boolean)
          : [];
      const next = parseConfig({ ...draft, claudeProtection: { ...protection, lanExceptions } });
      if (await onSave(next)) setHostInput(null);
      else setError("保存失败，请重试。");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Claude 保护设置无效");
    }
  }
  return (
    <>
      <section
        aria-labelledby="claude-protection-title"
        id="protection"
        tabIndex={-1}
        className="manager-card grid gap-5"
      >
        <div className="grid gap-2">
          <h2 id="claude-protection-title" className="text-base font-semibold tracking-tight">
            <ShieldCheck aria-hidden="true" /> Claude 环境与采集保护
          </h2>
          <p className="text-muted-foreground text-sm leading-relaxed">
            仅用于 Claude。保存后完全关闭并重开应用；关闭环境开关并重启后恢复系统读取。出口仍须通过
            IPv4 白名单核验。
          </p>
        </div>
        <form
          aria-label="Claude 保护配置"
          className="grid gap-5"
          onSubmit={(event) => {
            event.preventDefault();
            void submit();
          }}
        >
          <div className="grid gap-2">
            <label htmlFor="collection-mode" className="text-sm font-medium">
              采集保镖模式
            </label>
            <select
              className={selectClass}
              id="collection-mode"
              value={protection.mode}
              disabled={disabled}
              onChange={(event) => {
                const mode = event.target.value;
                if (mode === "off" || mode === "observe" || mode === "block") update({ mode });
              }}
            >
              <option value="off">关闭监测</option>
              <option value="observe">观察 · 记录未知信号</option>
              <option value="block">熔断 · 未知信号先断网并结束进程</option>
            </select>
            <p className="text-muted-foreground text-sm leading-relaxed">
              {protection.mode === "block"
                ? "未信任的未知读取会立即收回联网并结束 Claude。应用更新可能引入新信号，可在台账中核对后信任，或改回观察模式。"
                : protection.mode === "observe"
                  ? "记录设置、系统属性、遥测元数据和动态代码加载。Wi-Fi 与后台读取只记类别和次数，不保存内容。未知读取不会结束应用。"
                  : "停止记录采集信号；环境保护和出口核验仍按各自设置工作。"}
            </p>
          </div>
          <div className="grid gap-2">
            <label htmlFor="claude-region" className="text-sm font-medium">
              地区预设
            </label>
            <select
              className={selectClass}
              id="claude-region"
              value={preset}
              disabled={disabled}
              onChange={(event) => {
                const name = event.target.value;
                const region = regionPresets.find((item) => item.name === name);
                setPreset(name);
                if (!region) return;
                setDraft({
                  ...draft,
                  timezoneMode: "manual",
                  timezone: region.timezone,
                  language: region.language,
                  values: {
                    ...draft.values,
                    carrierName: "",
                    simCountry: region.country,
                    networkCountry: region.country,
                  },
                  spoof: { ...draft.spoof, timezone: true, language: true, carrier: true },
                  claudeProtection: {
                    ...protection,
                    location: {
                      enabled: true,
                      latitude: region.latitude,
                      longitude: region.longitude,
                    },
                  },
                });
              }}
            >
              <option value="">自定义 / 当前设置</option>
              {regionPresets.map((region) => (
                <option key={region.name} value={region.name}>
                  {region.name}
                </option>
              ))}
            </select>
            {preset && (
              <p className="text-muted-foreground text-sm">
                保存后同时使用 {draft.timezone}、{draft.language} 和{" "}
                {draft.values.simCountry.toUpperCase()} 国家代码。预设不会更换网络出口。
              </p>
            )}
          </div>
          <div className="grid gap-3">
            <div className="flex items-center justify-between gap-4">
              <span id="location-label" className="text-sm font-medium">
                模拟定位
              </span>
              <Switch
                aria-labelledby="location-label"
                checked={protection.location.enabled}
                disabled={disabled}
                onCheckedChange={(enabled) =>
                  update({ location: { ...protection.location, enabled } })
                }
              />
            </div>
            <Suspense
              fallback={
                <p role="status" className="text-muted-foreground text-sm">
                  正在加载选点工具…
                </p>
              }
            >
              <LocationPicker
                point={protection.location}
                disabled={disabled}
                onChange={(point) => {
                  setPreset("");
                  update({ location: { ...point, enabled: true } });
                }}
              />
            </Suspense>
            <div className="grid grid-cols-2 gap-3">
              {(["latitude", "longitude"] as const).map((key) => (
                <div className="grid gap-1.5" key={key}>
                  <label htmlFor={`claude-${key}`} className="text-sm">
                    {key === "latitude" ? "纬度" : "经度"}
                  </label>
                  <Input
                    id={`claude-${key}`}
                    type="number"
                    step="any"
                    min={key === "latitude" ? -90 : -180}
                    max={key === "latitude" ? 90 : 180}
                    disabled={disabled}
                    value={Number.isNaN(protection.location[key]) ? "" : protection.location[key]}
                    onChange={(event) => {
                      setPreset("");
                      update({
                        location: {
                          ...protection.location,
                          [key]: event.target.value === "" ? NaN : Number(event.target.value),
                        },
                      });
                    }}
                  />
                </div>
              ))}
            </div>
            <p className="text-muted-foreground text-sm leading-relaxed">
              不读取真实位置，不授予定位权限。只有粗略定位权限时返回至少 3 km
              精度；尚未授权时仍拒绝访问。
            </p>
          </div>
          <fieldset className="border-border min-w-0 border-t pt-4">
            <legend className="pr-3 text-sm font-semibold">内网与后台访问</legend>
            <div className="flex items-center justify-between gap-4">
              <label htmlFor="claude-lan" className="text-sm font-medium">
                隔离内网
              </label>
              <Switch
                id="claude-lan"
                checked={protection.isolateLan}
                disabled={disabled}
                onCheckedChange={(checked) => {
                  update({ isolateLan: checked });
                }}
              />
            </div>
            <p className="text-muted-foreground mt-1.5 text-sm leading-relaxed">
              限制 Claude 直连局域网、回环和链路本地等地址。对整个应用生效。
            </p>
            <div className="mt-3 grid min-w-0 gap-1.5 pb-3">
              <label htmlFor="lan-exceptions" className="text-sm">
                允许访问的内网 IPv4
              </label>
              <Input
                id="lan-exceptions"
                disabled={disabled || !protection.isolateLan}
                value={protection.isolateLan ? hosts : protection.lanExceptions.join(", ")}
                placeholder="例如 192.168.1.10"
                autoComplete="off"
                spellCheck={false}
                onChange={(event) => {
                  setHostInput(event.target.value);
                  setError("");
                }}
              />
              <p className="text-muted-foreground text-sm leading-relaxed">
                可留空。最多 16
                个私有地址，用逗号分隔。例外仍需通过出口核验，换网后同一地址可能对应其他设备。
              </p>
            </div>
            <div className="border-border divide-border divide-y border-t">
              {renderControls(accessControls)}
            </div>
          </fieldset>
          <fieldset className="border-border min-w-0 border-t">
            <legend className="pr-3 text-sm font-semibold">设备与网络信息</legend>
            <div className="divide-border divide-y">{renderControls(toggles)}</div>
          </fieldset>
          {error && (
            <p role="alert" className="text-destructive break-words text-sm">
              {error}
            </p>
          )}
          <div className="flex flex-wrap gap-2">
            <Button type="submit" disabled={disabled || !dirty}>
              保存 Claude 保护
            </Button>
            <Button
              type="button"
              variant="outline"
              disabled={disabled || !dirty}
              onClick={() => {
                setDraft(config);
                setHostInput(null);
                setPreset("");
                setError("");
              }}
            >
              放弃修改
            </Button>
          </div>
        </form>
      </section>
      <CollectionReportPanel
        config={config}
        disabled={disabled}
        hookReady={hookReady}
        onSave={onSave}
      />
    </>
  );
}
