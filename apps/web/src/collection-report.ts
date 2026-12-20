const checkNames = [
  "location",
  "nearby",
  "sensors",
  "vpn",
  "device_tools",
  "root",
  "settings",
  "properties",
  "telemetry",
  "dynamic_code",
] as const;
const readChecks = [
  "background_calendar",
  "background_clipboard",
  "background_location",
  "locked_audio",
] as const;
type ReadCheck = (typeof readChecks)[number];
export type ProtectionCheck = (typeof checkNames)[number] | ReadCheck;
export interface CollectionSession {
  id: number;
  version: string;
  mode: "off" | "observe" | "block";
  checks: Record<(typeof checkNames)[number], "installed" | "off"> &
    Partial<Record<ReadCheck, "installed" | "off">>;
  startedAt: number;
}
export interface CollectionEvent {
  session: number;
  gate: string;
  signal: string;
  known: boolean;
  action: "observed" | "trusted" | "blocked" | "protected";
  firstSeen: number;
  lastSeen: number;
  observations: number;
  drift: boolean;
}
export interface CollectionReport {
  schemaVersion: 1;
  sessions: CollectionSession[];
  events: CollectionEvent[];
}

function object(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== "object" || Array.isArray(value))
    throw new Error("Claude 台账格式无效");
  return value as Record<string, unknown>;
}
function integer(value: unknown, minimum = 0): number {
  if (typeof value !== "number" || !Number.isSafeInteger(value) || value < minimum)
    throw new Error("Claude 台账数值无效");
  return value;
}
function timestamp(value: unknown, minimum = 1): number {
  const result = integer(value, minimum);
  if (result > 8640000000000000) throw new Error("Claude 台账时间超出范围");
  return result;
}
function choice<T extends string>(value: unknown, allowed: readonly T[]): T {
  if (typeof value !== "string" || !allowed.some((item) => item === value))
    throw new Error("Claude 台账状态无效");
  return value as T;
}
export function parseCollectionReport(input: unknown): CollectionReport {
  const value = object(input);
  if (
    value.schemaVersion !== 1 ||
    !Array.isArray(value.sessions) ||
    value.sessions.length > 20 ||
    !Array.isArray(value.events) ||
    value.events.length > 512
  )
    throw new Error("Claude 台账版本或记录数量无效");
  const sessions = value.sessions.map((entry: unknown): CollectionSession => {
    const row = object(entry);
    if (typeof row.version !== "string" || !/^[0-9.]{1,32}$/.test(row.version))
      throw new Error("Claude 台账应用版本无效");
    const checks = object(row.checks);
    // Persisted sessions from Hook 27 and earlier have no background-read checks.
    const names = readChecks.some((key) => key in checks)
      ? [...checkNames, ...readChecks]
      : checkNames;
    const normalized = Object.fromEntries(
      names.map((key) => [key, choice(checks[key], ["installed", "off"])]),
    );
    // All keys are constructed from validated check lists and every value is validated above.
    return {
      id: integer(row.id, 1),
      version: row.version,
      mode: choice(row.mode, ["off", "observe", "block"]),
      checks: normalized as CollectionSession["checks"],
      startedAt: timestamp(row.startedAt),
    };
  });
  const ids = new Set(sessions.map((session) => session.id));
  if (ids.size !== sessions.length) throw new Error("Claude 台账会话重复");
  const events = value.events.map((entry: unknown): CollectionEvent => {
    const row = object(entry);
    const session = integer(row.session, 1);
    if (
      !ids.has(session) ||
      typeof row.signal !== "string" ||
      !/^[a-z][a-z0-9_.-]{0,95}$/.test(row.signal) ||
      typeof row.known !== "boolean" ||
      typeof row.drift !== "boolean"
    )
      throw new Error("Claude 台账信号无效");
    const gate = choice(row.gate, [
      "sensitive",
      "setting",
      "property",
      "telemetry",
      "dynamic_code",
      "location",
      "nearby",
      "sensor",
      "network",
      "device_tool",
      "root",
    ]);
    if (
      (gate === "sensitive" &&
        (!row.known ||
          !signalLabels.has(row.signal) ||
          (row.action !== "observed" && row.action !== "protected"))) ||
      !row.signal.startsWith(`${gate}.`) ||
      (!row.known && !new RegExp(`^${gate}\\.unknown\\.[0-9a-f]{16}$`).test(row.signal)) ||
      (row.known && row.signal.includes(".unknown."))
    )
      throw new Error("Claude 台账未知信号必须使用名称摘要");
    const firstSeen = timestamp(row.firstSeen);
    const lastSeen = timestamp(row.lastSeen, firstSeen);
    return {
      session,
      gate,
      signal: row.signal,
      known: row.known,
      action: choice(row.action, ["observed", "trusted", "blocked", "protected"]),
      firstSeen,
      lastSeen,
      observations: integer(row.observations, 1),
      drift: row.drift,
    };
  });
  return { schemaVersion: 1, sessions, events };
}

const signalLabels = new Map([
  ["sensitive.calendar", "后台日历查询"],
  ["sensitive.clipboard", "后台剪贴板读取"],
  ["sensitive.coordinates", "后台坐标读取"],
  ["sensitive.locked_audio", "锁屏录音时段"],
  ["nearby.wifi_state", "Wi-Fi 开关状态"],
  ["nearby.wifi_band", "Wi-Fi 支持的频段"],
  ["nearby.wifi_standard", "Wi-Fi 无线标准"],
  ["nearby.wifi_security", "Wi-Fi 安全协议"],
  ["nearby.wifi_capability", "Wi-Fi 其他设备能力"],
  ["nearby.wifi_link", "Wi-Fi 信号、频率与速率"],
]);

export function collectionSignalLabel(signal: string): string {
  return signalLabels.get(signal) ?? signal;
}

export const protectionCheckLabels: Record<ProtectionCheck, string> = {
  background_calendar: "后台日历",
  background_clipboard: "后台剪贴板",
  background_location: "后台坐标",
  locked_audio: "锁屏静音",
  location: "模拟定位",
  nearby: "Wi-Fi 与蓝牙",
  sensors: "传感器",
  vpn: "VPN 视图",
  device_tools: "设备诊断采集",
  root: "Root 文件视图",
  settings: "设置读取监测",
  properties: "系统属性监测",
  telemetry: "遥测元数据监测",
  dynamic_code: "动态代码监测",
};
