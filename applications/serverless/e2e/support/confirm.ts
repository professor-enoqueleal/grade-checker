import { expect, Locator, Page } from '@playwright/test';

/** Clicks a link that asks for confirmation and confirms in the modal of the SPA; optionally checks its texts. */
export async function confirmAction(page: Page, link: Locator, texts: string[] = []) {
  await link.click();
  const modal = page.locator('#confirmModal');
  await expect(modal).toBeVisible();
  for (const text of texts) await expect(modal).toContainText(text);
  await page.locator('#confirm-action').click();
  await expect(modal).toBeHidden();
}
