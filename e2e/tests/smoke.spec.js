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
  // Google Play only lets in members of the testers group, so the page asks
  // for that first.
  const groupUrl = 'https://groups.google.com/g/thirty-testers';
  const playUrl = 'https://play.google.com/apps/testing/com.rudnam.thirty';
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  const joinLink = page.getByRole('link', { name: '1. Join the testers' });
  const playLink = page.getByRole('link', { name: '2. Get it on Google Play' });
  await expect(joinLink).toHaveAttribute('href', groupUrl);
  await expect(playLink).toHaveAttribute('href', playUrl);
  await page.getByRole('link', { name: 'Get the Android app' }).click();
  await expect(page).toHaveURL(/#android$/);
  await expect(joinLink).toBeInViewport();
  await page.locator('#android').screenshot({ path: test.info().outputPath('android-section.png') });
  await page.locator('#language-toggle').click();
  await expect(page.getByRole('link', { name: '1. テスターに参加' })).toHaveAttribute('href', groupUrl);
  await expect(page.getByRole('link', { name: '2. Google Playで入手' })).toHaveAttribute('href', playUrl);
  await page.locator('#android').screenshot({ path: test.info().outputPath('android-section-ja.png') });
  await page.locator('#language-toggle').click();
  await page.getByRole('link', { name: 'Get started' }).first().click();
  await expect(page).toHaveURL(/\/app\/$/);
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();

  // A link meant for the app on the old address goes to the app.
  await page.goto('/#/somewhere');
  await expect(page).toHaveURL(/\/app\/#\/somewhere$/);
});

test('the privacy policy is at /privacy, linked from the introduction', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('link', { name: 'Privacy policy' }).click();
  await expect(page).toHaveURL(/\/privacy$/);
  await expect(page.getByRole('heading', { level: 1, name: 'Privacy policy' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Deleting your data' })).toBeVisible();
  await page.screenshot({ path: test.info().outputPath('privacy.png'), fullPage: true });
});
