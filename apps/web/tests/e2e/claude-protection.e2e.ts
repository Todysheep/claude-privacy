import { expect, test } from "@playwright/test";

import defaults from "../../src/default-config.json" with { type: "json" };

test("unsaved protection edits survive another section save without reverting that section", async ({
  page,
}) => {
  await page.addInitScript(
    (config) => {
      localStorage.setItem("claude-privacy-preview", JSON.stringify(config));
    },
    {
      ...defaults,
      allowedIps: ["8.8.4.4"],
      values: { ...defaults.values, androidId: "0123456789abcdef" },
    },
  );
  await page.goto("/", { waitUntil: "networkidle" });
  const protection = page.getByRole("form", { name: "Claude 保护配置" });
  await protection.getByLabel("采集保镖模式").selectOption("block");
  const language = page.getByLabel("语言", { exact: true });
  await language.fill("en-GB");
  await page
    .locator("form")
    .filter({ has: language })
    .getByRole("button", { name: "保存", exact: true })
    .click();
  await expect(protection.getByLabel("采集保镖模式")).toHaveValue("block");
  await protection.getByRole("button", { name: "保存 Claude 保护" }).click();
  await expect(protection.getByRole("button", { name: "保存 Claude 保护" })).toBeDisabled();
  const saved = await page.evaluate(
    () => JSON.parse(localStorage.getItem("claude-privacy-preview") ?? "{}") as unknown,
  );
  expect(saved).toMatchObject({ language: "en-GB", claudeProtection: { mode: "block" } });
});

test("save a coherent Claude region and guard mode, then disable the environment on a second visit", async ({
  page,
}, info) => {
  await page.addInitScript(
    (config) => {
      if (!localStorage.getItem("claude-privacy-preview"))
        localStorage.setItem("claude-privacy-preview", JSON.stringify(config));
    },
    {
      ...defaults,
      allowedIps: ["8.8.4.4"],
      values: { ...defaults.values, androidId: "0123456789abcdef" },
    },
  );
  await page.goto("/", { waitUntil: "networkidle" });
  const form = page.getByRole("form", { name: "Claude 保护配置" });
  await form.getByLabel("采集保镖模式").selectOption("block");
  await form.getByLabel("地区预设").selectOption("日本 · 东京");
  await expect(form.getByLabel("纬度", { exact: true })).toHaveValue("35.6762");
  await form.getByRole("switch", { name: "隐藏 Wi-Fi 与蓝牙" }).check();
  await form.getByRole("switch", { name: "限制传感器" }).check();
  await form.getByRole("switch", { name: "隐藏 VPN 视图" }).check();
  await form.getByRole("button", { name: "保存 Claude 保护" }).click();
  await page.reload({ waitUntil: "networkidle" });
  await expect(form.getByLabel("采集保镖模式")).toHaveValue("block");
  await expect(form.getByRole("switch", { name: "模拟定位", exact: true })).toBeChecked();
  await expect(form.getByRole("switch", { name: "隐藏 Wi-Fi 与蓝牙" })).toBeChecked();
  await expect(page.getByLabel("语言", { exact: true })).toHaveValue("ja-JP");
  await expect(page.getByLabel(/自定义时区：Asia\/Tokyo/)).toBeVisible();
  const scrollTo = async (name: string, offset = 76) => {
    await page.getByRole("region", { name }).evaluate((element, margin) => {
      window.scrollTo(0, element.getBoundingClientRect().top + window.scrollY - margin);
    }, offset);
  };
  await page.setViewportSize({ width: 1280, height: 1200 });
  await scrollTo("Claude 环境与采集保护");
  await page.screenshot({ path: info.outputPath("claude-protection-desktop.png") });
  await scrollTo("目标视角与台账");
  await page.screenshot({ path: info.outputPath("claude-report-desktop.png") });
  await page.setViewportSize({ width: 390, height: 844 });
  await scrollTo("Claude 环境与采集保护");
  await page.screenshot({ path: info.outputPath("claude-protection-mobile.png") });
  await scrollTo("目标视角与台账", 480);
  await page.screenshot({ path: info.outputPath("claude-report-mobile.png") });
  await form.getByRole("switch", { name: "模拟定位", exact: true }).uncheck();
  await form.getByRole("switch", { name: "隐藏 Wi-Fi 与蓝牙" }).uncheck();
  await form.getByRole("switch", { name: "限制传感器" }).uncheck();
  await form.getByRole("switch", { name: "隐藏 VPN 视图" }).uncheck();
  await form.getByRole("button", { name: "保存 Claude 保护" }).click();
  await page.reload({ waitUntil: "networkidle" });
  await expect(form.getByRole("switch", { name: "模拟定位", exact: true })).not.toBeChecked();
  await expect(form.getByRole("switch", { name: "隐藏 Wi-Fi 与蓝牙" })).not.toBeChecked();
  await expect(
    page.getByText("浏览器预览无法读取原生台账，请在手机模块 WebUI 中查看。"),
  ).toBeVisible();
});

test("local network exceptions are explicit and background controls save independently", async ({
  page,
}) => {
  await page.addInitScript(
    (config) => {
      if (!localStorage.getItem("claude-privacy-preview"))
        localStorage.setItem("claude-privacy-preview", JSON.stringify(config));
    },
    {
      ...defaults,
      allowedIps: ["8.8.4.4"],
      values: { ...defaults.values, androidId: "0123456789abcdef" },
    },
  );
  await page.goto("/", { waitUntil: "networkidle" });
  const form = page.getByRole("form", { name: "Claude 保护配置" });
  const lan = form.getByRole("switch", { name: "隔离内网" });
  const hosts = form.getByLabel("允许访问的内网 IPv4");
  const save = form.getByRole("button", { name: "保存 Claude 保护" });
  await expect(lan).toBeChecked();
  await hosts.fill("8.8.8.8");
  await save.click();
  await expect(form.getByRole("alert")).toContainText("内网 IPv4");
  await hosts.fill("192.168.1.9, 10.0.0.5");
  await lan.uncheck();
  await expect(hosts).toBeDisabled();
  await lan.check();
  for (const name of ["限制后台日历", "限制后台剪贴板", "隐藏后台坐标", "锁屏静音"]) {
    const toggle = form.getByRole("switch", { name });
    await expect(toggle).toBeChecked();
    await toggle.uncheck();
  }
  await save.click();
  await expect(save).toBeDisabled();
  await page.reload({ waitUntil: "networkidle" });
  await expect(hosts).toHaveValue("192.168.1.9, 10.0.0.5");
  await expect(form.getByRole("switch", { name: "限制后台日历" })).not.toBeChecked();
  await lan.uncheck();
  await form.getByRole("button", { name: "放弃修改" }).click();
  await expect(lan).toBeChecked();
});
