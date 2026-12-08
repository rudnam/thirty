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

test('MCP OAuth 2.1 URL-only flow: register, authorize in browser, exchange code, and call /mcp', async ({ page }) => {
  const crypto = require('node:crypto');
  await signUp(page);

  const redirectUri = 'http://127.0.0.1:19999/callback';
  const regRes = await page.request.post('/oauth/register', {
    data: { client_name: 'Test Client', redirect_uris: [redirectUri] },
  });
  expect(regRes.status()).toBe(201);
  const { client_id } = await regRes.json();

  const verifier = 'playwright-pkce-verifier-with-enough-length-0123456789';
  const challenge = crypto.createHash('sha256').update(verifier).digest('base64url');

  // Intercept the localhost callback redirect so Playwright doesn't fail on an unserved port.
  let callbackUrl = '';
  await page.route('http://127.0.0.1:19999/**', async (route) => {
    callbackUrl = route.request().url();
    await route.fulfill({ status: 200, contentType: 'text/plain', body: 'ok' });
  });

  await page.goto(
    `/oauth/authorize?response_type=code&client_id=${encodeURIComponent(client_id)}&redirect_uri=${encodeURIComponent(redirectUri)}&code_challenge=${encodeURIComponent(challenge)}&code_challenge_method=S256&state=abc123&scope=mcp`,
  );
  await expect(page.getByRole('heading', { name: 'Connect Test Client' })).toBeVisible();
  await page.getByRole('button', { name: 'Allow' }).click();

  await expect.poll(() => callbackUrl).toContain('code=');
  const parsed = new URL(callbackUrl);
  expect(parsed.searchParams.get('state')).toBe('abc123');
  const code = parsed.searchParams.get('code');

  const tokRes = await page.request.post('/oauth/token', {
    form: {
      grant_type: 'authorization_code',
      code,
      redirect_uri: redirectUri,
      client_id,
      code_verifier: verifier,
    },
  });
  expect(tokRes.status()).toBe(200);
  const { access_token } = await tokRes.json();
  expect(access_token).toMatch(/^thirty_/);

  const mcpRes = await page.request.post('/mcp', {
    headers: { Authorization: `Bearer ${access_token}` },
    data: { jsonrpc: '2.0', id: 1, method: 'ping' },
  });
  expect(mcpRes.status()).toBe(200);
});
