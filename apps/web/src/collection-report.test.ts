import { expect, test } from "vite-plus/test";

import { parseCollectionReport } from "./collection-report";

const checks = Object.fromEntries(
  [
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
  ].map((key) => [key, "installed"]),
);
const report = {
  schemaVersion: 1,
  sessions: [{ id: 1, version: "1.261205.13", mode: "observe", checks, startedAt: 1000 }],
  events: [
    {
      session: 1,
      gate: "setting",
      signal: "setting.unknown.0123456789abcdef",
      known: false,
      action: "observed",
      firstSeen: 1000,
      lastSeen: 2000,
      observations: 1,
      drift: false,
    },
  ],
};

test("report parsing keeps only its public fields and rejects orphan sessions or raw unknown names", () => {
  const parsed = parseCollectionReport({
    ...report,
    token: "SECRET",
    events: [{ ...report.events[0], fingerprint: "SECRET", value: "SECRET" }],
  });
  expect(JSON.stringify(parsed)).not.toContain("SECRET");
  for (const change of [
    { session: 2 },
    { signal: "setting.android_id" },
    { gate: "telemetry" },
    { observations: 0 },
    { known: true },
  ]) {
    expect(() =>
      parseCollectionReport({ ...report, events: [{ ...report.events[0], ...change }] }),
    ).toThrow();
  }
});

test("report bounds and time ranges are checked before rendering", () => {
  expect(() =>
    parseCollectionReport({ ...report, events: Array(513).fill(report.events[0]) }),
  ).toThrow();
  expect(() =>
    parseCollectionReport({ ...report, sessions: Array(21).fill(report.sessions[0]) }),
  ).toThrow();
  expect(() =>
    parseCollectionReport({
      ...report,
      sessions: [{ ...report.sessions[0], startedAt: 9000000000000000 }],
    }),
  ).toThrow();
});
