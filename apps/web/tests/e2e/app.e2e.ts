import { expect, test } from "@playwright/test";
import type { Page } from "@playwright/test";

const visit = async (page: Page, path: string) => {
  await page.goto(path, { waitUntil: "networkidle" });
};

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
