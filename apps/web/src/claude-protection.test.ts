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
