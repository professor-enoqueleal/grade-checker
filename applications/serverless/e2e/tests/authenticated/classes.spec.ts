import { test, expect, Page } from '@playwright/test';
import { confirmAction } from '../../support/confirm';
import { classes } from '../../support/classes';
import { ajax, githubToken, groupId, skipWithoutToken } from '../../support/env';

/**
 * Capabilities serverless-classes-page and serverless-classes-api. The test has its own class and its own group, so the
 * class of the other tests is never archived or edited.
 */
test.describe('Classes', () => {

  test.skip(!githubToken, skipWithoutToken);

  const className = 'e2e-class';
  // public repository that no other test uses
  const group = { name: 'e2e-class-group', url: 'https://github.com/octocat/git-consortium', stored: 'octocat/git-consortium' };

  async function isAdmin(page: Page) {
    await page.goto(`/detail?id=${groupId}`);
    return (await page.locator('#content').getAttribute('data-admin')) === 'true';
  }

  /** Removes what an earlier run left: the class comes back active and the group is put in it, when both exist. */
  async function activeTestClass(page: Page): Promise<number> {
    const milestones = [{ number: 1, start: '2027-02-10', end: '2027-03-31' }, { number: 2, start: '2027-04-01', end: '2027-05-12' }];
    const old = (await classes(page)).find((c) => c.name === className);
    if (!old) return -1;
    if (old.archivedOn) expect((await page.request.post(`/api/classes/${old.id}/restore`, { headers: ajax })).ok()).toBeTruthy();
    expect((await page.request.put(`/api/classes/${old.id}`, { data: { name: className, milestones }, headers: ajax })).ok()).toBeTruthy();
    return old.id;
  }

  async function saveClass(page: Page) {
    await page.locator('#save-class').click();
    await expect(page.locator('#classModal')).toBeHidden();
  }

  test('from the new class to the archived one', async ({ page }) => {
    test.setTimeout(180_000);
    test.skip(!(await isAdmin(page)), 'the signed-in user is not in GRADE_CHECKER_ADMINS');
    await activeTestClass(page);

    await page.goto('/classes');
    await expect(page.locator('h4')).toHaveText('Manage classes');
    await expect(page.locator('#classes-table')).toBeVisible();

    // add (first run) with an error about a milestone in the form
    let line = page.locator('#classes-table tbody tr', { has: page.locator('.class-name', { hasText: new RegExp(`^${className}$`) }) });
    if ((await line.count()) === 0) {
      await page.locator('#add-class-link').click();
      await expect(page.locator('#classModalLabel')).toHaveText('Add a new class');
      await page.locator('#class-name').fill(className);
      await page.locator('#m1-start').fill('2027-02-10');
      await page.locator('#save-class').click();
      await expect(page.locator('#class-form-error')).toHaveText('Milestone 1: enter both dates or none.');
      await page.locator('#m1-end').fill('2027-03-31');
      await page.locator('#m2-start').fill('2027-04-01');
      await page.locator('#m2-end').fill('2027-05-12');
      await saveClass(page);
    }
    await expect(line.locator('.milestone-cell')).toHaveText(['Feb 10, 2027 – Mar 31, 2027', 'Apr 1, 2027 – May 12, 2027', 'Not configured']);
    const classId = Number(await line.getAttribute('data-class-id'));

    let id = '';
    try {
      // a group in it: the form starts in the newest active class
      const known = (await (await page.request.get('/api/groups')).json()) as Array<{ id: number; name: string }>;
      const archivedGroups = ((await (await page.request.get('/api/groups/archived')).json()) as { groups: Array<{ id: number; name: string }> }).groups;
      const left = archivedGroups.find((g) => g.name === group.name);
      if (left) expect((await page.request.post(`/api/groups/${left.id}/restore`, { headers: ajax })).ok()).toBeTruthy();
      await page.goto('/groups');
      if (!left && !known.some((g) => g.name === group.name)) {
        await page.locator('#add-group-link').click();
        await expect(page.locator('#group-class option:checked')).toHaveText(className);
        await page.locator('#group-name').fill(group.name);
        await page.locator('#repository-url').fill(group.url);
        await page.locator('#save-group').click();
        await expect(page.locator('#groupModal')).toBeHidden();
      }
      const row = page.locator('#groups-table tbody tr', { hasText: group.stored });
      await expect(row.locator('.group-class')).toHaveText(className);
      id = (await row.getAttribute('data-group-id'))!;

      // home under its class; the detail uses the milestones of the class
      await page.goto('/home');
      await expect(page.locator(`.class-title[data-class-id="${classId}"]`)).toHaveText(className);
      const config = async () => (await page.request.get(`/api/config?groupId=${id}`)).json() as Promise<{ periods: { key: string; start: string | null; hint: string }[] }>;
      expect((await config()).periods[0].start).toBe('2027-02-10');
      expect((await config()).periods[2].hint).toBe('Not configured');
      await page.goto(`/detail?id=${id}`);
      await expect(page.locator('#groupClass')).toHaveValue(className);

      // edit the dates: warning, and the new date is in use at once
      await page.goto('/classes');
      line = page.locator(`#classes-table tr[data-class-id="${classId}"]`);
      await expect(line.locator('.class-groups')).toHaveText('1');
      await line.locator('.edit-class-link').click();
      await expect(page.locator('#dates-change-warning')).toBeHidden();
      await page.locator('#m2-end').fill('2027-05-19');
      await expect(page.locator('#dates-change-warning')).toBeVisible();
      await saveClass(page);
      await expect(line.locator('.milestone-cell[data-milestone="2"]')).toHaveText('Apr 1, 2027 – May 19, 2027');

      // Cancel and Esc archive nothing, and the focus goes back to the link
      const archive = line.locator('.archive-class-link');
      const modal = page.locator('#confirmModal');
      for (const dismiss of [() => page.locator('#confirm-cancel').click(), () => page.keyboard.press('Escape')]) {
        await archive.click();
        await expect(page.locator('#confirm-cancel')).toBeFocused();
        await dismiss();
        await expect(modal).toBeHidden();
        await expect(archive).toBeFocused();
      }
      await expect(line).toHaveCount(1);

      // archive: the group disappears for everybody
      await confirmAction(page, archive, [`Archive ${className}?`, '1 group of the class disappears']);
      const old = page.locator(`#archived-classes-table tr[data-class-id="${classId}"]`);
      await expect(old).toHaveCount(1);
      expect((await page.request.get(`/api/groups/${id}`)).status()).toBe(404);
      await page.goto('/home');
      await expect(page.locator('.card .list-group-item', { hasText: group.name })).toHaveCount(0);

      // its grades stay for the administrator, without a link to the group
      await page.goto('/grades');
      await page.locator('#grades-class').selectOption({ label: `${className} (archived)` });
      await expect(page).toHaveURL(new RegExp(`/grades\\?class=${classId}$`));
      const rows = page.locator(`#grades-tbody tr[data-group-id="${id}"]`);
      await expect(rows.first()).toBeVisible();
      await expect(page.locator('#grades-tbody a')).toHaveCount(0);

      // restore
      await page.goto('/classes');
      await page.locator(`#archived-classes-table tr[data-class-id="${classId}"] .restore-class-link`).click();
      await expect(page.locator(`#classes-table tr[data-class-id="${classId}"]`)).toHaveCount(1);
      expect((await page.request.get(`/api/groups/${id}`)).status()).toBe(200);
    } finally {
      // out of the home and out of the default class of /grades
      await page.request.post(`/api/classes/${classId}/archive`, { headers: ajax });
    }
  });

  test('fits a phone, with the dates below the name', async ({ page }) => {
    test.skip(!(await isAdmin(page)), 'the signed-in user is not in GRADE_CHECKER_ADMINS');
    await page.setViewportSize({ width: 360, height: 800 });
    await page.goto('/classes');
    await expect(page.locator('#classes-table .milestone-inline').first()).toBeVisible();
    await expect(page.locator('#classes-table .milestone-cell').first()).toBeHidden();
    expect(await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)).toBe(false);
    expect(await page.locator('#classes-table').evaluate((t) => t.parentElement!.scrollWidth > t.parentElement!.clientWidth)).toBe(false);
  });

  test('non-administrators get 403 from the page and the API', async ({ page }) => {
    test.skip(await isAdmin(page), 'the signed-in user is an administrator');
    await page.goto('/classes');
    await expect(page.locator('#classes-page-error')).toHaveText('Only administrators can manage classes.');
    expect((await page.request.post('/api/classes', { data: { name: 'x' }, headers: ajax })).status()).toBe(403);
  });
});
