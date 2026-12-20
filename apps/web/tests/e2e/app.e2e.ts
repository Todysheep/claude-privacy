import { expect, test } from "@playwright/test";
import type { Page } from "@playwright/test";

import defaults from "../../src/default-config.json" with { type: "json" };

const visit = async (page: Page, path: string) => {
  await page.goto(path, { waitUntil: "networkidle" });
};

test("manager navigation reaches each panel without losing a protection draft", async ({
  page,
}) => {
  await page.addInitScript(
    (config) => {
      localStorage.setItem("claude-privacy-preview", JSON.stringify(config));
    },
    { ...defaults, allowedIps: ["8.8.4.4"] },
  );
  await page.setViewportSize({ width: 375, height: 812 });
  await visit(page, "/");
  const nav = page.getByRole("navigation", { name: "面板导航" });
  const go = async (name: string, title: string) => {
    const button = nav.getByRole("button", { name, exact: true });
    await button.click();
    await expect(button).toHaveAttribute("aria-current", "location");
    await expect(page.getByRole("heading", { name: title, exact: true })).toBeInViewport();
  };
  await go("保护", "Claude 环境与采集保护");
  const mode = page.getByLabel("采集保镖模式");
  await mode.selectOption("block");
  await go("设备", "设备与网络");
  await go("台账", "目标视角与台账");
  await go("首页", "等待启动核验");
  await go("保护", "Claude 环境与采集保护");
  await expect(mode).toHaveValue("block");
});

test("appearance choices persist independently of Android and can return to system mode", async ({
  page,
}) => {
  await page.emulateMedia({ colorScheme: "light" });
  await visit(page, "/");
  const open = page.getByRole("button", { name: "外观设置" });
  const pick = (name: string) => page.getByRole("radio", { name, exact: true });
  await open.click();
  await pick("轻简").check();
  await pick("松绿").check();
  await pick("深色").check();
  await page.getByRole("button", { name: "完成" }).click();
  await page.reload({ waitUntil: "networkidle" });
  await expect(page.locator("html")).toHaveClass(/\bdark\b/u);
  await open.click();
  for (const choice of ["轻简", "松绿", "深色"]) await expect(pick(choice)).toBeChecked();
  await pick("跟随系统").check();
  await expect(page.locator("html")).not.toHaveClass(/\bdark\b/u);
  await page.keyboard.press("Escape");
  await expect(page.getByRole("dialog")).not.toBeVisible();
  await expect(open).toBeFocused();
});

test("the home page names the module and shows first setup", async ({ page }) => {
  await visit(page, "/");

  await expect(page.getByRole("banner").getByText("Claude Hook", { exact: true })).toBeVisible();
  await expect(page.getByRole("heading", { name: "安装后壳" })).toBeVisible();
});

test("the theme follows the system before and after a reload", async ({ page }) => {
  await page.emulateMedia({ colorScheme: "dark" });
  await visit(page, "/");

  await expect(page.locator("html")).toHaveClass(/\bdark\b/u);

  await page.reload({ waitUntil: "networkidle" });
  await expect(page.locator("html")).toHaveClass(/\bdark\b/u);

  await page.emulateMedia({ colorScheme: "light" });
  await expect(page.locator("html")).not.toHaveClass(/\bdark\b/u);
  await page.reload({ waitUntil: "networkidle" });
  await expect(page.locator("html")).not.toHaveClass(/\bdark\b/u);
});
