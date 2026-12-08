// Screenshots of every screen at phone and desktop width. They land in
// e2e/test-results/ (and in CI's artifacts), so you can look at a change
// without running anything. The clock is pinned to the sample's morning
// (Sunday 6 December 2026, 08:05) and the account holds the sample days, so
// the screens match the Android app's screenshots.
const { test, expect, signUp, pinClock, seedDays } = require('./fixtures');

test.use({ timezoneId: 'UTC' });

for (const [name, viewport] of [
  ['phone', { width: 390, height: 844 }],
  ['desktop', { width: 1280, height: 800 }],
]) {
  test(`screens at ${name} width`, async ({ page }) => {
    test.setTimeout(60_000);
    await page.setViewportSize(viewport);
    const shot = async (label) => {
      // Nothing may overflow sideways.
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
      expect(overflow, `${label} overflows sideways`).toBeLessThanOrEqual(0);
      await page.evaluate(() => document.fonts.ready);
      await page.mouse.move(0, 0); // nothing hovered
      await page.screenshot({ path: test.info().outputPath(`${name}-${label}.png`), fullPage: true, animations: 'disabled', caret: 'hide' });
    };

    await page.goto('/');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    // Let every section in, as if scrolled through.
    await page.evaluate(() => document.querySelectorAll('.reveal').forEach((el) => el.classList.add('in')));
    await shot('00-introduction');

    await pinClock(page);
    await page.goto('/app/');
    await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
    await shot('01-sign-in');

    await signUp(page);
    await seedDays(page);
    await page.reload();
    await expect(page.getByRole('button', { name: 'Sketch', exact: true })).toBeVisible();
    await shot('02-choose');

    await page.getByRole('textbox', { name: 'What’s your one thing today?' }).fill('Call Lola');
    await page.getByRole('button', { name: 'Later today' }).click();
    await page.getByRole('button', { name: 'After work 6:00 pm' }).click();
    await expect(page.getByRole('button', { name: 'Set for After work · 6:00 pm' })).toBeVisible();
    await shot('03-when');

    await page.getByRole('button', { name: 'Set for After work · 6:00 pm' }).click();
    await expect(page.getByText('In 9 h 55 min')).toBeVisible();
    await shot('04-chosen');

    await page.getByRole('button', { name: 'Start now anyway 30 min' }).click();
    await page.clock.fastForward('05:50');
    await expect(page.getByRole('timer')).toHaveText('24:10');
    await shot('05-running');
    await page.getByRole('button', { name: 'Back' }).click();
    await expect(page.getByText('Keeps running. Come back any time.')).toBeVisible();
    await shot('05b-running-away');
    await page.getByRole('button', { name: 'Back to the session' }).click();

    await page.getByRole('button', { name: 'Pause' }).click();
    await page.clock.fastForward('03:00');
    await page.getByRole('button', { name: 'Resume' }).click();
    await page.clock.fastForward('05:34');
    await page.getByRole('button', { name: 'Pause' }).click();
    await expect(page.getByRole('timer')).toHaveText('18:36');
    await shot('06-paused');

    await page.getByRole('button', { name: 'Resume' }).click();
    await page.clock.fastForward('18:36');
    await expect(page.getByText('keep going or finish')).toBeVisible();
    await shot('07-time-up');

    await page.getByRole('button', { name: 'Keep going' }).click();
    await page.clock.fastForward('04:12');
    await expect(page.getByRole('timer')).toHaveText('34:12');
    await shot('08-past-thirty');

    await page.getByRole('button', { name: 'Done' }).click();
    await page
      .getByRole('textbox', { name: 'Add a note?' })
      .fill('Lola told the story about the typhoon again. I asked more this time.');
    await shot('09-line');

    await page.getByRole('button', { name: 'Save' }).click();
    await expect(page.getByText('5 of 6 days')).toBeVisible();
    await shot('10-finished');

    await page.getByRole('link', { name: 'Thread', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'November' })).toBeVisible();
    await shot('11-thread');

    await page.getByRole('link', { name: 'Today', exact: true }).click();
    await page.getByRole('link', { name: 'Settings' }).click();
    await expect(page.getByRole('heading', { name: 'Settings' })).toBeVisible();
    await shot('12-settings');

    // Dark, as the device or the setting says.
    await page.getByRole('button', { name: /^After work/ }).click();
    await shot('12b-time-dialog');
    await page.getByRole('button', { name: 'Cancel' }).click();
    await page.getByRole('radio', { name: 'Dark' }).click();
    await page.getByRole('link', { name: 'Today', exact: true }).click();
    await expect(page.getByText('5 of 6 days this month.')).toBeVisible();
    await shot('13-finished-dark');
    await page.getByRole('link', { name: 'Thread', exact: true }).click();
    await shot('14-thread-dark');

    // In Japanese.
    await page.getByRole('link', { name: 'Today', exact: true }).click();
    await page.getByRole('link', { name: 'Settings' }).click();
    await page.getByRole('radio', { name: 'Light' }).click();
    await page.getByRole('radiogroup', { name: 'Language' }).getByRole('radio', { name: '日本語' }).click();
    await page.getByRole('link', { name: '今日', exact: true }).click();
    await expect(page.getByText('今月は6日中5日。')).toBeVisible();
    await shot('15-finished-ja');
    await page.getByRole('link', { name: '履歴' }).last().click();
    await expect(page.getByRole('heading', { name: '11月' })).toBeVisible();
    await shot('16-thread-ja');
  });
}

test('the day in Japanese, chosen and paused, at phone width', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  const shot = async (label) => {
    await page.mouse.move(0, 0); // nothing hovered
    await page.screenshot({ path: test.info().outputPath(`phone-${label}.png`), fullPage: true, caret: 'hide' });
  };
  await pinClock(page);
  await signUp(page);
  await seedDays(page, 'ja');
  await page.getByRole('link', { name: 'Settings' }).click();
  await page.getByRole('radiogroup', { name: 'Language' }).getByRole('radio', { name: '日本語' }).click();
  await page.getByRole('link', { name: '今日', exact: true }).click();
  await expect(page.getByText('もう一度', { exact: true })).toBeVisible();
  await shot('20-choose-ja');
  await page.getByRole('textbox', { name: '今日やることは？' }).fill('ロラに電話する');
  await page.getByRole('button', { name: '今日のあとで' }).click();
  await page.getByRole('button', { name: /^仕事のあと/ }).click();
  await shot('21-when-ja');
  await page.getByRole('button', { name: '仕事のあと · 18:00に設定' }).click();
  await expect(page.getByText('あと9時間55分')).toBeVisible();
  await shot('22-chosen-ja');
  await page.getByRole('button', { name: 'いますぐはじめる 30分' }).click();
  await page.clock.fastForward('05:50');
  await shot('23-running-ja');
  await page.getByRole('button', { name: '一時停止' }).click();
  await shot('24-paused-ja');
});
