const { test, expect, signUp } = require('./fixtures');

test('create an MCP token in Settings, use /mcp, and revoke it', async ({ page }) => {
  await signUp(page);
  await page.getByRole('link', { name: 'Settings' }).click();
  await expect(page.getByRole('heading', { name: 'MCP' })).toBeVisible();

  await page.getByLabel('Token name').fill('Claude Code');
  await page.getByRole('button', { name: 'Create token' }).click();

  const secretEl = page.locator('.token-secret');
  await expect(secretEl).toBeVisible();
  const token = (await secretEl.textContent()).trim();
  expect(token).toMatch(/^thirty_/);

  // Initialize and call tools over /mcp with the Bearer token.
  const initRes = await page.request.post('/mcp', {
    headers: { Authorization: `Bearer ${token}` },
    data: { jsonrpc: '2.0', id: 1, method: 'initialize', params: { protocolVersion: '2025-03-26' } },
  });
  expect(initRes.status()).toBe(200);
  const initBody = await initRes.json();
  expect(initBody.result.serverInfo.name).toBe('thirty');

  const setRes = await page.request.post('/mcp', {
    headers: { Authorization: `Bearer ${token}` },
    data: {
      jsonrpc: '2.0',
      id: 2,
      method: 'tools/call',
      params: { name: 'set_day', arguments: { date: '2026-12-06', target: 'Write from MCP', at: 'lunch' } },
    },
  });
  expect(setRes.status()).toBe(200);
  const setBody = await setRes.json();
  expect(setBody.result.isError).toBe(false);
  expect(setBody.result.content[0].text).toContain('Write from MCP');

  const getRes = await page.request.post('/mcp', {
    headers: { Authorization: `Bearer ${token}` },
    data: {
      jsonrpc: '2.0',
      id: 3,
      method: 'tools/call',
      params: { name: 'get_day', arguments: { date: '2026-12-06' } },
    },
  });
  expect(getRes.status()).toBe(200);
  const getBody = await getRes.json();
  expect(getBody.result.content[0].text).toContain('Write from MCP');

  // Reloading Settings shows the token name and prefix, never the secret again.
  await page.reload();
  await expect(page.getByText('Claude Code')).toBeVisible();
  await expect(page.locator('.token-secret')).toHaveCount(0);

  // Revoking the token stops /mcp from accepting it.
  await page.getByRole('button', { name: 'Revoke' }).click();
  await expect(page.getByText('Claude Code')).toHaveCount(0);

  const deniedRes = await page.request.post('/mcp', {
    headers: { Authorization: `Bearer ${token}` },
    data: { jsonrpc: '2.0', id: 4, method: 'ping' },
  });
  expect(deniedRes.status()).toBe(401);
});
