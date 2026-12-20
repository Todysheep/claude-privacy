import { expect, test } from "vite-plus/test";

import { collectionSignalLabel, parseCollectionReport } from "./collection-report";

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

test("Wi-Fi queries show their category and repeated observations without arguments or results", () => {
  const event = {
    ...report.events[0],
    gate: "nearby",
    signal: "nearby.wifi_band",
    known: true,
    action: "protected",
    observations: 15,
    argument: "band",
    result: "secret",
  };
  const parsed = parseCollectionReport({ ...report, events: [event] });
  const [read] = parsed.events;
  expect(read).toMatchObject({ signal: "nearby.wifi_band", observations: 15, action: "protected" });
  expect(read).not.toHaveProperty("argument");
  expect(read).not.toHaveProperty("result");
  expect(collectionSignalLabel(event.signal)).toBe("Wi-Fi 支持的频段");
  expect(collectionSignalLabel("nearby.wifi_scan")).toBe("nearby.wifi_scan");
});

test("older sessions retain their own checks and sensitive reads have labels without private content", () => {
  const current = {
    ...checks,
    background_calendar: "installed",
    background_location: "off",
    background_clipboard: "installed",
    locked_audio: "installed",
  };
  const parsed = parseCollectionReport({
    ...report,
    sessions: [...report.sessions, { ...report.sessions[0], id: 2, checks: current }],
    events: [
      {
        ...report.events[0],
        session: 2,
        gate: "sensitive",
        signal: "sensitive.calendar",
        known: true,
        action: "protected",
        observations: 3,
      },
    ],
  });
  expect(parsed.sessions[0]?.checks).not.toHaveProperty("locked_audio");
  expect(parsed.sessions[1]?.checks).toMatchObject(current);
  expect(collectionSignalLabel("sensitive.calendar")).toBe("后台日历查询");
  expect(parsed.events[0]?.observations).toBe(3);
});

test("sensitive reports never expose arbitrary text or invent partial installation checks", () => {
  const event = {
    ...report.events[0],
    gate: "sensitive",
    known: true,
    signal: "sensitive.clipboard",
    action: "protected",
  };
  for (const change of [
    { signal: "sensitive.private_text" },
    { action: "blocked" },
    { known: false, signal: "sensitive.unknown.0123456789abcdef" },
  ]) {
    expect(() => parseCollectionReport({ ...report, events: [{ ...event, ...change }] })).toThrow();
  }
  expect(() =>
    parseCollectionReport({
      ...report,
      sessions: [{ ...report.sessions[0], checks: { ...checks, locked_audio: "off" } }],
    }),
  ).toThrow();
});
