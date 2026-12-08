const { test, expect, signUp, pinClock } = require('./fixtures');

test('Calendar section in Settings validates links and When? shows free windows', async ({ page }) => {
  await pinClock(page);
  await signUp(page);

  // Settings shows Calendar section and validates invalid link against the server.
  await page.getByRole('link', { name: 'Settings' }).click();
  await expect(page.getByRole('heading', { name: 'Calendar' })).toBeVisible();

  await page.getByLabel('Calendar link').fill('http://127.0.0.1/bad.ics');
  await page.getByRole('button', { name: 'Connect' }).click();
  await expect(page.getByRole('alert')).toBeVisible();

  // Mock connected status + disconnect in Settings.
  let connected = false;
  await page.route('**/api/calendar', async (route) => {
    const method = route.request().method();
    if (method === 'GET') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(connected ? { connected: true, name: 'Work', host: 'calendar.google.com' } : { connected: false }),
      });
      return;
    }
    if (method === 'PUT') {
      connected = true;
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ connected: true, name: 'Work', host: 'calendar.google.com' }),
      });
      return;
    }
    if (method === 'DELETE') {
      connected = false;
      await route.fulfill({ status: 204 });
      return;
    }
    await route.continue();
  });

  const shot = async (label) => {
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(overflow, `${label} overflows sideways`).toBeLessThanOrEqual(0);
    await page.evaluate(() => document.fonts.ready);
    await page.mouse.move(0, 0);
    await page.screenshot({ path: test.info().outputPath(label), fullPage: true, animations: 'disabled', caret: 'hide' });
  };

  await page.getByLabel('Calendar link').fill('https://calendar.google.com/calendar/ical/test/basic.ics');
  await page.getByRole('button', { name: 'Connect' }).click();
  await expect(page.getByText('Work', { exact: true })).toBeVisible();
  await expect(page.getByText('Connected')).toBeVisible();
  await shot('calendar-settings.png');

  // When? shows dimmed busy moments, Open today chips, and overlap hint.
  await page.route('**/api/calendar/free*', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        connected: true,
        busy: [
          { start: '12:00', end: '13:00' },
          { start: '18:00', end: '19:00' },
        ],
        free: [
          { start: '08:15', end: '12:00' },
          { start: '13:00', end: '18:00' },
        ],
      }),
    });
  });

  await page.getByRole('link', { name: 'Today', exact: true }).click();
  await page.getByRole('textbox', { name: 'What’s your one thing today?' }).fill('Read a chapter');
  await page.getByRole('button', { name: 'Later today' }).click();

  await expect(page.getByText('Open today')).toBeVisible();
  await expect(page.getByRole('button', { name: /After work/ })).toHaveClass(/chip-dim/);

  // Tapping an open slot selects its start time.
  await page.getByRole('button', { name: /1:00 pm/ }).click();
  await expect(page.getByRole('button', { name: 'Set for 1:00 pm' })).toBeVisible();

  // Tapping a busy moment shows the subtle overlap note.
  await page.getByRole('button', { name: /After work/ }).click();
  await expect(page.getByText('Looks busy on your calendar. We’ll still remind you then.')).toBeVisible();
  await shot('calendar-when.png');

  // Disconnect from Settings.
  await page.getByRole('button', { name: 'Back' }).click();
  await page.getByRole('link', { name: 'Settings' }).click();
  await page.getByRole('button', { name: 'Disconnect' }).click();
  await expect(page.getByLabel('Calendar link')).toBeVisible();
});
