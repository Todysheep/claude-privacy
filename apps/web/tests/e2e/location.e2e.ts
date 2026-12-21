import { expect, test } from "@playwright/test";

import defaults from "../../src/default-config.json" with { type: "json" };

test.beforeEach(async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 });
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
});

test("mobile input owns the keyboard area, including portalled time zone search", async ({
  page,
}) => {
  const nav = page.getByRole("navigation", { name: "面板导航" });
  const input = page.getByLabel("允许访问的内网 IPv4");
  await input.fill("192.168.0.2");
  await page.setViewportSize({ width: 375, height: 390 });
  await expect(nav).toBeHidden();
  await expect(input).toBeInViewport();
  await input.blur();
  await page.setViewportSize({ width: 375, height: 812 });
  await expect(nav).toBeVisible();
  await page.getByLabel(/自定义时区：UTC · UTC/).click();
  await page.getByRole("combobox", { name: "搜索时区" }).fill("Tokyo");
  await expect(nav).toBeHidden();
  await page.keyboard.press("Escape");
  await expect(nav).toBeVisible();
});

test("an offline map selection can be cancelled, refined, saved and reopened", async ({ page }) => {
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.message));
  const form = page.getByRole("form", { name: "Claude 保护配置" });
  const open = form.getByRole("button", { name: "地图选点" });
  const dialog = page.getByRole("dialog", { name: "地图选点" });
  const lat = form.getByLabel("纬度", { exact: true });
  const lon = form.getByLabel("经度", { exact: true });
  await page.context().setOffline(true);
  await open.click();
  const country = dialog.getByLabel("国家或地区");
  const city = dialog.getByLabel("城市", { exact: true });
  await country.selectOption({ label: "美国" });
  await city.selectOption({ label: "纽约" });
  await dialog.getByRole("button", { name: "取消" }).click();
  await expect(lat).toHaveValue("37.7749");
  await expect(form.getByRole("switch", { name: "模拟定位" })).not.toBeChecked();
  await open.click();
  await country.selectOption({ label: "日本" });
  await expect(city.getByRole("option", { name: "纽约", exact: true })).toHaveCount(0);
  await expect(dialog.getByRole("button", { name: "使用此位置" })).toBeDisabled();
  await country.selectOption({ label: "美国" });
  await dialog.getByLabel("筛选城市").fill("New York");
  await expect(city.getByRole("option", { name: "旧金山", exact: true })).toHaveCount(0);
  await city.selectOption({ label: "纽约" });
  const confirm = dialog.getByRole("button", { name: "使用此位置" });
  await confirm.click();
  await expect(lat).toHaveValue("40.7128");
  await expect(lon).toHaveValue("-74.006");
  await expect(form.getByRole("switch", { name: "模拟定位" })).toBeChecked();
  await open.click();
  await dialog.getByRole("button", { name: "放大地图" }).click();
  await dialog.getByLabel("选点地图").click({ position: { x: 90, y: 85 } });
  await confirm.click();
  await expect(lat).not.toHaveValue("40.7128");
  await expect(lon).not.toHaveValue("-74.006");
  const selected = await lat.inputValue();
  await form.getByRole("button", { name: "保存 Claude 保护" }).click();
  await page.context().setOffline(false);
  await page.reload({ waitUntil: "networkidle" });
  await expect(lat).toHaveValue(selected);
  await expect(page.getByLabel("语言", { exact: true })).toHaveValue("en-US");
  expect(errors).toEqual([]);
});
