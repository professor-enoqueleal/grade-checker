import { expect, Page } from '@playwright/test';

export interface TestClass { id: number; name: string; groups: number; archivedOn: string | null; milestones: { number: number; start: string | null; end: string | null }[] }

/** Classes, newest first (GET /api/classes, administrators). */
export async function classes(page: Page): Promise<TestClass[]> {
  const response = await page.request.get('/api/classes');
  expect(response.ok(), `classes: ${response.status()}`).toBeTruthy();
  return ((await response.json()) as { classes: TestClass[] }).classes;
}

/** Class of the groups of the tests: the first one, created by the backend from milestones.properties. */
export async function currentClassId(page: Page): Promise<number> {
  return Math.min(...(await classes(page)).filter((c) => !c.archivedOn).map((c) => c.id));
}
