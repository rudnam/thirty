// Japanese: the app follows the device's language until someone picks one,
// and the introduction page shares that choice.
const { test, expect, signUp } = require('./fixtures');

test.describe('on a Japanese device', () => {
  test.use({ locale: 'ja-JP' });

  test('the app and its messages are in Japanese', async ({ page }) => {
    await page.goto('/app/');
    await expect(page.getByRole('heading', { name: 'ログイン' })).toBeVisible();
    await page.getByLabel('メールアドレス').fill('nobody@example.com');
    await page.getByLabel('パスワード').fill('wrong-password');
    await page.getByRole('button', { name: 'ログイン' }).click();
    // The server's English message, shown in Japanese.
    await expect(page.getByRole('alert')).toHaveText('メールアドレスまたはパスワードが正しくありません');
  });

  test('English can be picked, and the introduction keeps it', async ({ page }) => {
    await page.goto('/app/');
    await page.getByRole('button', { name: 'English' }).click();
    await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
    await page.goto('/');
    await expect(page.getByRole('link', { name: 'Get started' }).first()).toBeVisible();
  });
});

test('the introduction switches to Japanese and back', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: '日本語' }).click();
  await expect(page.getByRole('link', { name: 'はじめる' }).first()).toBeVisible();
  // The app opens in the language picked here.
  await page.getByRole('link', { name: 'はじめる' }).first().click();
  await expect(page.getByRole('heading', { name: 'ログイン' })).toBeVisible();
  await page.goto('/');
  await page.getByRole('button', { name: 'English' }).click();
  await expect(page.getByRole('link', { name: 'Get started' }).first()).toBeVisible();
});

test('the day is in Japanese too', async ({ page }) => {
  await signUp(page);
  await page.getByRole('link', { name: 'Settings' }).click();
  await page.getByRole('radiogroup', { name: 'Language' }).getByRole('radio', { name: '日本語' }).click();
  await expect(page.getByRole('heading', { name: '設定' })).toBeVisible();
  await page.getByRole('radiogroup', { name: '言語' }).getByRole('radio', { name: '自動' }).click();
  await expect(page.getByRole('heading', { name: 'Settings' })).toBeVisible();
  await page.getByRole('radiogroup', { name: 'Language' }).getByRole('radio', { name: '日本語' }).click();
  await expect(page.getByRole('heading', { name: '設定' })).toBeVisible();
  await page.getByRole('link', { name: '今日', exact: true }).click();
  await expect(page.getByRole('heading', { name: '今日やることは？' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'いますぐはじめる 30分' })).toBeDisabled();
});
