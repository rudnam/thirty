const { test, expect } = require('./fixtures');

test('health check reports ok', async ({ request }) => {
  const res = await request.get('/healthz');
  expect(res.ok()).toBe(true);
  expect((await res.json()).status).toBe('ok');
});

test('the web app is installable: manifest and icons are served', async ({ request }) => {
  const manifest = await (await request.get('/manifest.webmanifest')).json();
  expect(manifest.display).toBe('standalone');
  for (const icon of manifest.icons) {
    expect((await request.get(icon.src)).ok(), icon.src).toBe(true);
  }
});

test('client-side routes load the app', async ({ page }) => {
  await page.goto('/app/some/deep/link');
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test('the introduction at / leads to the app at /app/', async ({ page }) => {
  const playUrl = 'https://play.google.com/apps/internaltest/4701150261349070528';
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  const playLink = page.getByRole('link', { name: 'Get it on Google Play' }).first();
  await expect(playLink).toBeVisible();
  await expect(playLink).toHaveAttribute('href', playUrl);
  await page.locator('#language-toggle').click();
  const jaPlayLink = page.getByRole('link', { name: 'Google Playで入手' }).first();
  await expect(jaPlayLink).toBeVisible();
  await expect(jaPlayLink).toHaveAttribute('href', playUrl);
  await page.locator('#language-toggle').click();
  await page.getByRole('link', { name: 'Get started' }).first().click();
  await expect(page).toHaveURL(/\/app\/$/);
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();

  // A link meant for the app on the old address goes to the app.
  await page.goto('/#/somewhere');
  await expect(page).toHaveURL(/\/app\/#\/somewhere$/);
});

test('the privacy policy at /privacy is served and translates', async ({ page }) => {
  await page.goto('/privacy');
  await expect(page.getByRole('heading', { level: 1, name: 'Privacy policy' })).toBeVisible();
  await page.locator('#language-toggle').click();
  await expect(page.getByRole('heading', { level: 1, name: 'プライバシーポリシー' })).toBeVisible();
});
