// The day: choose what, when, the half hour (begin, pause, resume, time up,
// keep going, done), one line, and the thread. The clock is pinned to the
// sample's morning, Sunday 6 December 2026 at 08:05, and moves only when a
// test moves it.
const { test, expect, signUp, pinClock, seedDays, TODAY } = require('./fixtures');

test.use({ timezoneId: 'UTC' });

const what = (page) => page.getByRole('textbox', { name: 'What’s your one thing today?' });

test('choose, when, the half hour, one line, and the thread', async ({ page }) => {
  await pinClock(page);
  await signUp(page);

  // What: one thing.
  await expect(page.getByRole('heading', { name: 'What’s your one thing today?' })).toBeVisible();
  await expect(page.getByText('Sunday, December 6')).toBeVisible();
  await expect(page.getByText('Good morning')).toBeVisible();
  await what(page).fill('Call Lola');
  await page.getByRole('button', { name: 'Later today' }).click();

  // When: after work, at its default time.
  await expect(page.getByRole('heading', { name: 'When?' })).toBeVisible();
  await expect(page.getByText('Or leave it open for any time today.')).toBeVisible();
  await page.getByRole('button', { name: 'After work 6:00 pm' }).click();
  await expect(page.getByText('We’ll remind you then.')).toBeVisible();
  await page.getByRole('button', { name: 'Set for After work · 6:00 pm' }).click();

  // Chosen, waiting.
  await expect(page.getByRole('heading', { name: 'Call Lola' })).toBeVisible();
  await expect(page.getByText('Today', { exact: true }).first()).toBeVisible();
  // Set for later: plainly planned, and starting now is fine too.
  await expect(page.getByText('Planned for After work · 6:00 pm.')).toBeVisible();
  await expect(page.getByText('In 9 h 55 min')).toBeVisible();
  // A first day says how it goes.
  await expect(page.getByText('Begin when you’re ready: thirty minutes, then one line if you like.')).toBeVisible();
  await page.getByRole('button', { name: 'Start now anyway 30 min' }).click();

  // The half hour, counting down from the time it began.
  const timer = page.getByRole('timer');
  await expect(timer).toHaveText('30:00');
  await page.clock.fastForward('05:50');
  await expect(timer).toHaveText('24:10');
  await expect(page.getByText('left', { exact: true })).toBeVisible();

  // Leaving the session doesn't stop it, and the way back is plain.
  await page.getByRole('button', { name: 'Back' }).click();
  await expect(page.getByText('Running · 24:10 left')).toBeVisible();
  await expect(page.getByText('Keeps running. Come back any time.')).toBeVisible();
  await page.getByRole('button', { name: 'Back to the session' }).click();
  await expect(timer).toHaveText('24:10');

  // Paused, the time stands still.
  await page.getByRole('button', { name: 'Pause' }).click();
  await expect(page.getByText('paused', { exact: true })).toBeVisible();
  await page.clock.fastForward('10:00');
  await expect(timer).toHaveText('24:10');
  // A reload keeps it: the day is in this browser and on the server.
  await page.reload();
  await expect(timer).toHaveText('24:10');
  await page.getByRole('button', { name: 'Resume' }).click();

  // Time up: thirty minutes, and an offer to keep going.
  await page.clock.fastForward('24:10');
  await expect(page.getByText('Thirty minutes', { exact: true })).toBeVisible();
  await expect(timer).toHaveText('30:00');
  await expect(page.getByText('keep going or finish')).toBeVisible();
  await page.getByRole('button', { name: 'Keep going' }).click();
  await page.clock.fastForward('04:12');
  await expect(page.getByText('past thirty')).toBeVisible();
  await expect(timer).toHaveText('34:12');
  await page.getByRole('button', { name: 'Done' }).click();

  // One line, optional.
  await expect(page.getByRole('heading', { name: 'Add a note?' })).toBeVisible();
  await expect(page.getByText('34 min done')).toBeVisible();
  await expect(page.getByText('Optional.')).toBeVisible();
  const keep = page.getByRole('button', { name: 'Save' });
  await expect(keep).toBeDisabled();
  const line = 'Lola told the story about the typhoon again. I asked more this time.';
  await page.getByRole('textbox', { name: 'Add a note?' }).fill(line);
  await keep.click();

  // Finished: plainly done, and what comes next.
  await expect(page.getByRole('heading', { name: 'Done for today.' })).toBeVisible();
  await expect(page.getByText('Call Lola')).toBeVisible();
  await expect(page.getByText(line)).toBeVisible();
  await expect(page.getByText('Pick one thing again tomorrow.')).toBeVisible();
  await expect(page.getByText('1 of 1 day this month.')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Today', exact: true })).toHaveAttribute('aria-current', 'page');

  // The server keeps the day as it was lived.
  await expect
    .poll(async () => {
      const { days } = await (await page.request.get('/api/days')).json();
      const d = days.find((x) => x.date === TODAY);
      return d && [d.status, d.at, Math.round(d.elapsed_ms / 1000), d.line];
    })
    .toEqual(['done', 'after_work', 34 * 60 + 12, line]);

  // The thread, from the finished screen's own way on.
  await page.getByRole('link', { name: 'See history' }).click();
  await expect(page.getByRole('link', { name: 'Thread', exact: true })).toHaveAttribute('aria-current', 'page');
  await expect(page.getByRole('heading', { name: 'December' })).toBeVisible();
  await expect(page.getByText('1 of 1 day')).toBeVisible();
  await expect(page.getByText(line)).toBeVisible();
  await expect(page.getByText('Call Lola · 34 min')).toBeVisible();
  await page.getByRole('link', { name: 'Today', exact: true }).click();
  await expect(page.getByText(line)).toBeVisible();
});

test('skipping the line still counts, and a line can be added later', async ({ page }) => {
  await pinClock(page);
  await signUp(page);
  // Chosen and started at once: Enter is "Start now".
  await what(page).fill('Stretch');
  await what(page).press('Enter');
  await expect(page.getByRole('timer')).toHaveText('30:00');
  await page.clock.fastForward('12:00');
  await page.getByRole('button', { name: 'Finish early' }).click();
  await expect(page.getByText('12 of 30 minutes')).toBeVisible();
  await page.getByRole('button', { name: 'Skip' }).click();
  await expect(page.getByRole('heading', { name: 'Done for today.' })).toBeVisible();
  await expect(page.getByText('Stretch')).toBeVisible();
  await expect(page.getByText('1 of 1 day this month.')).toBeVisible();
  await page.getByRole('button', { name: 'Add a note' }).click();
  await page.getByRole('textbox', { name: 'Add a note?' }).fill('Slow, and it helped.');
  await page.getByRole('textbox', { name: 'Add a note?' }).press('Enter');
  await expect(page.getByText('Slow, and it helped.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Edit note' })).toBeVisible();
});

test('one tap reuses a past choice, set for later, and changed', async ({ page }) => {
  await pinClock(page);
  await signUp(page);
  await seedDays(page);
  await page.reload();

  await expect(page.getByText('Pick from recent.')).toBeVisible();
  const againLayout = await page.evaluate(() => {
    const chips = [...document.querySelectorAll('.again .chip')];
    return {
      count: chips.length,
      tops: [...new Set(chips.map((el) => Math.round(el.getBoundingClientRect().top)))],
      overflow: document.documentElement.scrollWidth - window.innerWidth,
    };
  });
  expect(againLayout.count).toBeGreaterThan(1);
  expect(againLayout.tops).toHaveLength(1);
  expect(againLayout.overflow).toBeLessThanOrEqual(0);
  const scrollRight = page.getByRole('button', { name: 'Scroll right' });
  await expect(scrollRight).toBeVisible();
  await scrollRight.click();
  await expect.poll(() => page.evaluate(() => document.querySelector('.again .chips').scrollLeft)).toBeGreaterThan(0);
  const scrollLeft = page.getByRole('button', { name: 'Scroll left' });
  await expect(scrollLeft).toBeVisible();
  await scrollLeft.click();
  await expect.poll(() => page.evaluate(() => document.querySelector('.again .chips').scrollLeft)).toBe(0);
  await page.getByRole('button', { name: 'Sketch', exact: true }).click();
  await expect(what(page)).toHaveValue('Sketch');
  await page.getByRole('button', { name: 'Later today' }).click();
  await expect(page.getByRole('heading', { name: 'When?' })).toBeVisible();
  await expect(page.getByText('Sketch', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Pick a time' }).click();
  await page.getByRole('textbox', { name: 'Hour' }).fill('7');
  await page.getByRole('textbox', { name: 'Minute' }).fill('30');
  await page.getByRole('radio', { name: 'PM' }).click();
  await page.getByRole('button', { name: 'OK', exact: true }).click();
  await page.getByRole('button', { name: 'Set for 7:30 pm' }).click();

  // The days before today show above it.
  await expect(page.getByRole('heading', { name: 'Sketch' })).toBeVisible();
  await expect(page.getByText('Walked to the river. The water was louder than I remembered.')).toBeVisible();

  // Changed before it begins.
  await page.getByRole('button', { name: 'Change' }).click();
  await expect(page.getByText('Something else today')).toBeVisible();
  await what(page).fill('Guitar');
  await page.getByRole('button', { name: 'Later today' }).click();
  await page.getByRole('button', { name: 'Set for 7:30 pm' }).click();
  await expect(page.getByRole('heading', { name: 'Guitar' })).toBeVisible();

  // No way to push it to tomorrow: a day not done is simply a dot.
  await expect(page.getByRole('button', { name: 'Move to tomorrow' })).toHaveCount(0);
});

test('the thread reads the days back by month, gaps as dots', async ({ page }) => {
  await pinClock(page);
  await signUp(page);
  await seedDays(page);
  await page.goto('/app/#/thread');
  await expect(page.getByRole('heading', { name: 'December' })).toBeVisible();
  await expect(page.getByText('4 of 5 days')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'November' })).toBeVisible();
  await expect(page.getByText('22 of 29 days')).toBeVisible();
  await expect(page.getByText('Sketched the balcony plants. First drawing in two years. Bad, but mine.')).toBeVisible();
  await expect(page.getByText('Fix the bike chain · 52 min')).toBeVisible();
  // A missed day is a dot, named for screen readers by its date.
  await expect(page.getByRole('listitem', { name: 'Fri 4' })).toBeVisible();
  await expect(page.getByRole('img', { name: 'Each day of the month as a bar, as tall as the time it took' })).toHaveCount(2);
});

test('a new account has an empty thread', async ({ page }) => {
  await signUp(page);
  await page.getByRole('link', { name: 'Thread', exact: true }).click();
  await expect(page.getByText('No history yet.')).toBeVisible();
});

test.describe('validation', () => {
  test('nothing goes on without a choice, and a choice is one line of at most 140 characters', async ({ page }) => {
    await signUp(page);
    const start = page.getByRole('button', { name: 'Start now 30 min' });
    const later = page.getByRole('button', { name: 'Later today' });
    await expect(start).toBeDisabled();
    await expect(later).toBeDisabled();
    await what(page).fill('   ');
    await expect(start).toBeDisabled();
    await what(page).press('Enter');
    await expect(page.getByRole('timer')).toHaveCount(0);
    await expect(page.getByRole('heading', { name: 'When?' })).toHaveCount(0);
    await what(page).fill('x'.repeat(200));
    await expect(what(page)).toHaveValue('x'.repeat(140));
  });

  test("the server's refusal is shown, in the language in use", async ({ page }) => {
    await pinClock(page);
    await signUp(page);
    await page.route('**/api/days/*', (route) =>
      route.request().method() === 'PUT'
        ? route.fulfill({ status: 400, contentType: 'application/json', body: JSON.stringify({ error: "what you'll do must be 1 to 140 characters" }) })
        : route.continue(),
    );
    await what(page).fill('Call Lola');
    await page.getByRole('button', { name: 'Later today' }).click();
    await page.getByRole('button', { name: 'Any time today' }).click();
    await expect(page.getByRole('alert')).toHaveText("what you'll do must be 1 to 140 characters");

    await page.getByRole('link', { name: 'Settings' }).click();
    await page.getByRole('button', { name: /^Before work/ }).click();
    await page.getByRole('textbox', { name: 'Hour' }).fill('8');
    await page.getByRole('textbox', { name: 'Minute' }).fill('15');
    await page.getByRole('radio', { name: 'AM' }).click();
    await page.getByRole('button', { name: 'OK', exact: true }).click();
    await expect(page.getByRole('button', { name: 'Before work, 8:15 am' })).toBeVisible();
    await page.getByRole('radiogroup', { name: 'Language' }).getByRole('radio', { name: '日本語' }).click();
    await page.getByRole('link', { name: '今日', exact: true }).click();
    await page.getByRole('button', { name: '変更' }).click();
    await page.getByRole('button', { name: '今日のあとで' }).click();
    await page.getByRole('button', { name: /^仕事の前/ }).click();
    await page.getByRole('button', { name: '仕事の前 · 8:15に設定' }).click();
    await expect(page.getByRole('alert')).toHaveText('やることは1〜140文字にしてください');
  });

  test('the server refuses a day that breaks the rules', async ({ page }) => {
    await signUp(page);
    const put = (body) => page.request.put(`/api/days/${TODAY}`, { data: { status: 'set', updated_at: new Date().toISOString(), ...body } });
    for (const [body, message] of [
      [{ target: 'x'.repeat(141) }, "what you'll do must be 1 to 140 characters"],
      [{ target: 'Walk', at: '25:00' }, 'when must be a moment of the day or a time like 07:30'],
      [{ target: 'Walk', line: 'x'.repeat(281) }, 'the line must be at most 280 characters'],
    ]) {
      const res = await put(body);
      expect(res.status()).toBe(400);
      expect((await res.json()).error).toBe(message);
    }
  });
});

test('the named moments follow Settings', async ({ page }) => {
  await signUp(page);
  await page.getByRole('link', { name: 'Settings' }).click();
  await page.getByRole('button', { name: /^After work/ }).click();
  await page.getByRole('textbox', { name: 'Hour' }).fill('5');
  await page.getByRole('textbox', { name: 'Minute' }).fill('30');
  await page.getByRole('radio', { name: 'PM' }).click();
  await page.getByRole('button', { name: 'OK', exact: true }).click();
  await page.getByRole('link', { name: 'Today', exact: true }).click();
  await what(page).fill('Walk, no phone');
  await page.getByRole('button', { name: 'Later today' }).click();
  await expect(page.getByRole('button', { name: 'After work 5:30 pm' })).toBeVisible();
});
