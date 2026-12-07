// The demo: anyone can try the app with sample data, in English or
// Japanese, without an account (DEMO, on by default when sign-up is).
const { test, expect } = require('./fixtures');

test('the introduction page opens a demo with sample data', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('link', { name: 'Try the demo' }).first().click();
  await expect(page.getByRole('note')).toContainText('This is a demo with sample data.');
  // A month and a bit of someone's days: one tap brings one back.
  await expect(page.getByRole('button', { name: 'Walk, no phone' })).toBeVisible();
  await expect(page).toHaveURL(/\/app\/$/); // ?demo is gone, so a reload doesn't start another

  // It's a real account: today can be chosen.
  await page.getByRole('button', { name: 'Walk, no phone' }).click();
  await page.getByRole('button', { name: 'Later today' }).click();
  await page.getByRole('button', { name: 'Any time today' }).click();
  await expect(page.getByRole('heading', { name: 'Walk, no phone' })).toBeVisible();
  await expect(page.getByRole('note')).toContainText('This is a demo with sample data.');

  // The thread is full.
  await page.getByRole('link', { name: 'Thread', exact: true }).click();
  await expect(page.getByText('Walked to the river. The water was louder than I remembered.')).toBeVisible();
  await page.getByRole('link', { name: 'Today', exact: true }).click();

  // From the demo to an account of one's own.
  await page.getByRole('button', { name: 'Create your account' }).click();
  await expect(page.getByRole('heading', { name: 'Create an account' })).toBeVisible();
});

test('the sign-in screen offers the demo, and ending it signs out', async ({ page }) => {
  await page.goto('/app/');
  await page.getByRole('button', { name: 'Try the demo' }).click();
  await expect(page.getByRole('button', { name: 'Sketch' })).toBeVisible();
  await page.getByRole('link', { name: 'Settings' }).click();
  await expect(page.getByText('Demo', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'End demo' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test.describe('in Japanese', () => {
  test.use({ locale: 'ja-JP' });

  test('the demo is in Japanese', async ({ page }) => {
    await page.goto('/app/');
    await page.getByRole('button', { name: 'デモを試す' }).click();
    await expect(page.getByRole('note')).toContainText('サンプルデータのデモです。');
    await expect(page.getByRole('button', { name: 'スマホなしで散歩' })).toBeVisible();
    await page.screenshot({ path: test.info().outputPath('demo-ja.png'), fullPage: true });
  });
});
