import { expect, test } from "vite-plus/test";

import { defaultConfig, parseConfig } from "./privacy-config";

test("installed configurations receive an observing guard without enabling environment changes", () => {
  const { claudeProtection, ...installed } = defaultConfig;
  const upgraded = parseConfig(installed);
  expect(upgraded).toEqual(defaultConfig);
  expect(claudeProtection.mode).toBe("observe");
  expect(claudeProtection.location.enabled).toBe(false);
  expect(claudeProtection.nearby).toBe(false);
  expect(claudeProtection.sensors).toBe(false);
  expect(claudeProtection.vpn).toBe(false);
});

test("invalid protection settings never silently fall back to a permissive configuration", () => {
  for (const invalid of [
    null,
    [],
    { mode: "allow" },
    { ...defaultConfig.claudeProtection, mode: ["observe"] },
    { ...defaultConfig.claudeProtection, trustedSignals: ["secret token"] },
  ]) {
    expect(() => parseConfig({ ...defaultConfig, claudeProtection: invalid })).toThrow();
  }
  for (const latitude of [NaN, Infinity, 91, -91, "37.7"]) {
    expect(() =>
      parseConfig({
        ...defaultConfig,
        claudeProtection: {
          ...defaultConfig.claudeProtection,
          location: { enabled: true, latitude, longitude: 0 },
        },
      }),
    ).toThrow();
  }
});

test("published backups default to isolated LAN and restricted background reads, while keeping explicit choices", () => {
  const old = {
    mode: "off",
    trustedSignals: [],
    location: { enabled: false, latitude: 0, longitude: 0 },
    nearby: true,
    sensors: false,
    vpn: false,
    deviceTools: false,
  };
  const load = (fields: Record<string, unknown>) =>
    parseConfig({ ...defaultConfig, claudeProtection: { ...old, ...fields } }).claudeProtection;
  const flags = {
    isolateLan: true,
    backgroundCalendar: true,
    backgroundClipboard: true,
    backgroundLocation: true,
    lockedAudio: true,
  };
  expect(load({})).toMatchObject({ ...old, ...flags, lanExceptions: [] });
  for (const key of Object.keys(flags)) {
    expect(load({ [key]: false })).toMatchObject({ [key]: false });
    for (const value of [null, 1, "false"]) expect(() => load({ [key]: value })).toThrow();
  }
  expect(load({ lanExceptions: ["10.1.1.1", "172.31.0.1", "10.1.1.1"] })).toMatchObject({
    lanExceptions: ["10.1.1.1", "172.31.0.1"],
  });
  for (const lanExceptions of [
    null,
    "10.0.0.1",
    [123],
    ["127.0.0.1"],
    ["172.32.0.1"],
    ["10.1.01.1"],
    ["192.168.1.1/24"],
    ["192.168.1.256"],
    ["8.8.8.8"],
    Array(17).fill("10.0.0.1"),
  ])
    expect(() => load({ lanExceptions })).toThrow();
});
