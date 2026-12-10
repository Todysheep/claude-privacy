import type { PrivacyConfig } from "./privacy-config";

export interface ClaudeProtection {
  mode: "off" | "observe" | "block";
  trustedSignals: string[];
  location: { enabled: boolean; latitude: number; longitude: number };
  nearby: boolean;
  sensors: boolean;
  vpn: boolean;
  deviceTools: boolean;
}

export function mergeClaudeDraft(
  draft: PrivacyConfig,
  previous: PrivacyConfig,
  saved: PrivacyConfig,
): PrivacyConfig {
  const merged = {
    ...saved,
    claudeProtection: { ...saved.claudeProtection },
    values: { ...saved.values },
    spoof: { ...saved.spoof },
  };
  const changed = (before: unknown, after: unknown) =>
    JSON.stringify(before) !== JSON.stringify(after);
  for (const key of ["mode", "location", "nearby", "sensors", "vpn", "deviceTools"] as const) {
    if (changed(previous.claudeProtection[key], draft.claudeProtection[key]))
      Object.assign(merged.claudeProtection, { [key]: draft.claudeProtection[key] });
  }
  for (const key of ["timezoneMode", "timezone", "language"] as const) {
    if (changed(previous[key], draft[key])) Object.assign(merged, { [key]: draft[key] });
  }
  for (const key of ["carrierName", "simCountry", "networkCountry"] as const) {
    if (changed(previous.values[key], draft.values[key])) merged.values[key] = draft.values[key];
  }
  for (const key of ["timezone", "language", "carrier"] as const) {
    if (previous.spoof[key] !== draft.spoof[key]) merged.spoof[key] = draft.spoof[key];
  }
  return merged;
}

export function parseClaudeProtection(value: unknown): ClaudeProtection {
  if (!value || typeof value !== "object" || Array.isArray(value))
    throw new Error("Claude 保护设置无效");
  if (
    !("mode" in value) ||
    typeof value.mode !== "string" ||
    !["off", "observe", "block"].includes(value.mode)
  )
    throw new Error("采集保镖模式无效");
  if (
    !("trustedSignals" in value) ||
    !Array.isArray(value.trustedSignals) ||
    value.trustedSignals.length > 128 ||
    !value.trustedSignals.every(
      (entry: unknown) => typeof entry === "string" && /^[a-z][a-z0-9_.-]{0,95}$/.test(entry),
    )
  )
    throw new Error("信任信号列表无效");
  for (const key of ["nearby", "sensors", "vpn", "deviceTools"] as const) {
    if (!(key in value) || typeof Reflect.get(value, key) !== "boolean")
      throw new Error(`缺少 Claude ${key} 开关`);
  }
  if (
    !("location" in value) ||
    !value.location ||
    typeof value.location !== "object" ||
    Array.isArray(value.location) ||
    !("enabled" in value.location) ||
    typeof value.location.enabled !== "boolean" ||
    !("latitude" in value.location) ||
    typeof value.location.latitude !== "number" ||
    !Number.isFinite(value.location.latitude) ||
    Math.abs(value.location.latitude) > 90 ||
    !("longitude" in value.location) ||
    typeof value.location.longitude !== "number" ||
    !Number.isFinite(value.location.longitude) ||
    Math.abs(value.location.longitude) > 180
  )
    throw new Error("模拟定位需要有效的纬度（-90～90）和经度（-180～180）");
  // Every field has been checked above; unknown fields are intentionally not persisted.
  return {
    mode: value.mode as ClaudeProtection["mode"],
    trustedSignals: [...new Set(value.trustedSignals)],
    location: {
      enabled: value.location.enabled,
      latitude: value.location.latitude,
      longitude: value.location.longitude,
    },
    nearby: Reflect.get(value, "nearby") === true,
    sensors: Reflect.get(value, "sensors") === true,
    vpn: Reflect.get(value, "vpn") === true,
    deviceTools: Reflect.get(value, "deviceTools") === true,
  };
}

export const regionPresets = [
  {
    name: "美国 · 旧金山",
    timezone: "America/Los_Angeles",
    language: "en-US",
    country: "us",
    latitude: 37.7749,
    longitude: -122.4194,
  },
  {
    name: "美国 · 纽约",
    timezone: "America/New_York",
    language: "en-US",
    country: "us",
    latitude: 40.7128,
    longitude: -74.006,
  },
  {
    name: "日本 · 东京",
    timezone: "Asia/Tokyo",
    language: "ja-JP",
    country: "jp",
    latitude: 35.6762,
    longitude: 139.6503,
  },
  {
    name: "新加坡",
    timezone: "Asia/Singapore",
    language: "en-SG",
    country: "sg",
    latitude: 1.3521,
    longitude: 103.8198,
  },
  {
    name: "英国 · 伦敦",
    timezone: "Europe/London",
    language: "en-GB",
    country: "gb",
    latitude: 51.5074,
    longitude: -0.1278,
  },
  {
    name: "德国 · 柏林",
    timezone: "Europe/Berlin",
    language: "de-DE",
    country: "de",
    latitude: 52.52,
    longitude: 13.405,
  },
  {
    name: "加拿大 · 多伦多",
    timezone: "America/Toronto",
    language: "en-CA",
    country: "ca",
    latitude: 43.6532,
    longitude: -79.3832,
  },
  {
    name: "澳大利亚 · 悉尼",
    timezone: "Australia/Sydney",
    language: "en-AU",
    country: "au",
    latitude: -33.8688,
    longitude: 151.2093,
  },
] as const;
