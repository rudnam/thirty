package server_test

import (
	"bytes"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"net/http"
	"net/url"
	"strings"
	"testing"
	"time"

	"github.com/rudnam/thirty/internal/config"
	"github.com/rudnam/thirty/internal/days"
	"github.com/rudnam/thirty/internal/mcp"
)

type rpcResp struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id"`
	Result  json.RawMessage `json:"result"`
	Error   *struct {
		Code    int    `json:"code"`
		Message string `json:"message"`
	} `json:"error"`
}

func mcpCall(t *testing.T, tsURL, token string, id any, method string, params any) (int, rpcResp) {
	t.Helper()
	payload := map[string]any{
		"jsonrpc": "2.0",
		"method":  method,
	}
	if id != nil {
		payload["id"] = id
	}
	if params != nil {
		payload["params"] = params
	}
	b, _ := json.Marshal(payload)
	req, _ := http.NewRequest("POST", tsURL+"/mcp", bytes.NewReader(b))
	req.Header.Set("Content-Type", "application/json")
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	var out rpcResp
	if resp.StatusCode == http.StatusOK || resp.StatusCode == http.StatusBadRequest {
		_ = json.NewDecoder(resp.Body).Decode(&out)
	}
	return resp.StatusCode, out
}

func callMCPTool(t *testing.T, tsURL, token string, name string, args map[string]any) (string, bool) {
	t.Helper()
	code, resp := mcpCall(t, tsURL, token, 1, "tools/call", map[string]any{
		"name":      name,
		"arguments": args,
	})
	if code != 200 || resp.Error != nil {
		t.Fatalf("tools/call %s: status=%d err=%+v", name, code, resp.Error)
	}
	var res struct {
		Content []struct {
			Type string `json:"type"`
			Text string `json:"text"`
		} `json:"content"`
		IsError bool `json:"isError"`
	}
	if err := json.Unmarshal(resp.Result, &res); err != nil {
		t.Fatalf("unmarshal tool result: %v", err)
	}
	if len(res.Content) != 1 {
		t.Fatalf("expected 1 content item, got %d", len(res.Content))
	}
	return res.Content[0].Text, res.IsError
}

func TestAPITokensCRUDAndAuth(t *testing.T) {
	ts := newTestServer(t, func(c *config.Config) {
		c.Demo = true
	})
	alice := newClient(t, ts)
	bob := newClient(t, ts)
	alice.signup("alice@example.com")
	bob.signup("bob@example.com")

	// Empty list initially.
	var listResp struct {
		Tokens []mcp.Token `json:"tokens"`
	}
	if code := alice.do("GET", "/api/tokens", nil, &listResp); code != 200 || len(listResp.Tokens) != 0 {
		t.Fatalf("initial list: %d %+v", code, listResp)
	}

	// Validation: empty or too-long name.
	if code := alice.do("POST", "/api/tokens", map[string]string{"name": "   "}, nil); code != 400 {
		t.Errorf("empty token name: %d, want 400", code)
	}
	if code := alice.do("POST", "/api/tokens", map[string]string{"name": strings.Repeat("a", 65)}, nil); code != 400 {
		t.Errorf("long token name: %d, want 400", code)
	}

	// Create token.
	var created mcp.CreatedToken
	if code := alice.do("POST", "/api/tokens", map[string]string{"name": "Claude Code"}, &created); code != 201 {
		t.Fatalf("create token: %d", code)
	}
	if !strings.HasPrefix(created.Secret, "thirty_") || created.Prefix != created.Secret[:12] {
		t.Fatalf("unexpected token shape: %+v", created)
	}

	// List returns metadata without secret.
	if code := alice.do("GET", "/api/tokens", nil, &listResp); code != 200 || len(listResp.Tokens) != 1 || listResp.Tokens[0].Name != "Claude Code" {
		t.Fatalf("list after create: %d %+v", code, listResp)
	}

	// Bob cannot see or delete Alice's token (404, not 403).
	if code := bob.do("GET", "/api/tokens", nil, &listResp); code != 200 || len(listResp.Tokens) != 0 {
		t.Fatalf("bob sees alice's tokens: %d %+v", code, listResp)
	}
	if code := bob.do("DELETE", fmt.Sprintf("/api/tokens/%d", created.ID), nil, nil); code != 404 {
		t.Errorf("bob delete alice token: %d, want 404", code)
	}
	if code := alice.do("DELETE", "/api/tokens/not-a-number", nil, nil); code != 400 {
		t.Errorf("bad token id: %d, want 400", code)
	}

	// Demo accounts cannot manage API tokens.
	demo := newClient(t, ts)
	if code := demo.do("POST", "/api/demo", map[string]string{"tz": "UTC"}, nil); code != 201 {
		t.Fatalf("start demo: %d", code)
	}
	if code := demo.do("GET", "/api/tokens", nil, nil); code != 403 {
		t.Errorf("demo list tokens: %d, want 403", code)
	}
	if code := demo.do("POST", "/api/tokens", map[string]string{"name": "x"}, nil); code != 403 {
		t.Errorf("demo create token: %d, want 403", code)
	}

	// Missing / invalid token on /mcp returns 401.
	if code, _ := mcpCall(t, ts.URL, "", 1, "ping", nil); code != 401 {
		t.Errorf("missing token: %d, want 401", code)
	}
	if code, _ := mcpCall(t, ts.URL, "thirty_invalid", 1, "ping", nil); code != 401 {
		t.Errorf("invalid token: %d, want 401", code)
	}

	// Valid token works and updates last_used_at.
	if code, _ := mcpCall(t, ts.URL, created.Secret, 1, "ping", nil); code != 200 {
		t.Fatalf("valid token ping: %d, want 200", code)
	}
	alice.do("GET", "/api/tokens", nil, &listResp)
	if listResp.Tokens[0].LastUsedAt == nil {
		t.Errorf("expected last_used_at to be set after MCP call")
	}

	// Revoke token -> 204, and /mcp rejects it.
	if code := alice.do("DELETE", fmt.Sprintf("/api/tokens/%d", created.ID), nil, nil); code != 204 {
		t.Fatalf("delete token: %d, want 204", code)
	}
	if code, _ := mcpCall(t, ts.URL, created.Secret, 1, "ping", nil); code != 401 {
		t.Errorf("revoked token: %d, want 401", code)
	}
}

func TestMCPTokenLimit(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("limit@example.com")
	for i := 1; i <= 20; i++ {
		if code := c.do("POST", "/api/tokens", map[string]string{"name": fmt.Sprintf("tok-%d", i)}, nil); code != 201 {
			t.Fatalf("create token %d: %d", i, code)
		}
	}
	if code := c.do("POST", "/api/tokens", map[string]string{"name": "tok-21"}, nil); code != 400 {
		t.Errorf("21st token: %d, want 400", code)
	}
}

func TestMCPProtocolAndTools(t *testing.T) {
	ts := newTestServer(t)
	alice, bob := newClient(t, ts), newClient(t, ts)
	alice.signup("alice@example.com")
	bob.signup("bob@example.com")

	var tok mcp.CreatedToken
	if code := alice.do("POST", "/api/tokens", map[string]string{"name": "test"}, &tok); code != 201 {
		t.Fatalf("create token: %d", code)
	}

	// GET and DELETE /mcp -> 405.
	for _, method := range []string{"GET", "DELETE"} {
		req, _ := http.NewRequest(method, ts.URL+"/mcp", nil)
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		resp.Body.Close()
		if resp.StatusCode != 405 {
			t.Errorf("%s /mcp: %d, want 405", method, resp.StatusCode)
		}
	}

	// initialize
	code, initResp := mcpCall(t, ts.URL, tok.Secret, 1, "initialize", map[string]any{
		"protocolVersion": "2025-03-26",
		"clientInfo":      map[string]string{"name": "test-client", "version": "1.0"},
	})
	if code != 200 || initResp.Error != nil {
		t.Fatalf("initialize: %d %+v", code, initResp.Error)
	}
	var initResult struct {
		ProtocolVersion string `json:"protocolVersion"`
		ServerInfo      struct {
			Name string `json:"name"`
		} `json:"serverInfo"`
	}
	_ = json.Unmarshal(initResp.Result, &initResult)
	if initResult.ProtocolVersion != "2025-03-26" || initResult.ServerInfo.Name != "thirty" {
		t.Fatalf("unexpected initialize result: %+v", initResult)
	}

	// notifications/initialized -> 202
	if code, _ := mcpCall(t, ts.URL, tok.Secret, nil, "notifications/initialized", nil); code != 202 {
		t.Errorf("notification: %d, want 202", code)
	}

	// tools/list -> 9 tools
	code, listResp := mcpCall(t, ts.URL, tok.Secret, 2, "tools/list", nil)
	if code != 200 || listResp.Error != nil {
		t.Fatalf("tools/list: %d %+v", code, listResp.Error)
	}
	var toolsResult struct {
		Tools []struct {
			Name string `json:"name"`
		} `json:"tools"`
	}
	_ = json.Unmarshal(listResp.Result, &toolsResult)
	if len(toolsResult.Tools) != 9 {
		t.Fatalf("expected 9 tools, got %d", len(toolsResult.Tools))
	}

	// Unknown method -> -32601
	code, unkResp := mcpCall(t, ts.URL, tok.Secret, 3, "nonexistent/method", nil)
	if code != 200 || unkResp.Error == nil || unkResp.Error.Code != -32601 {
		t.Errorf("unknown method: %d %+v", code, unkResp.Error)
	}

	// Bad JSON -> 400 with -32700
	req, _ := http.NewRequest("POST", ts.URL+"/mcp", strings.NewReader("{bad json"))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Authorization", "Bearer "+tok.Secret)
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	var badResp rpcResp
	_ = json.NewDecoder(resp.Body).Decode(&badResp)
	resp.Body.Close()
	if resp.StatusCode != 400 || badResp.Error == nil || badResp.Error.Code != -32700 {
		t.Errorf("bad json: status=%d err=%+v", resp.StatusCode, badResp.Error)
	}

	// Tool workflow: set_day -> start_day -> pause_day -> finish_day -> set_line -> roll_day -> get_thread
	text, isErr := callMCPTool(t, ts.URL, tok.Secret, "set_day", map[string]any{
		"date":   "2026-12-06",
		"target": "Write MCP server",
		"at":     "before_work",
	})
	if isErr || !strings.Contains(text, `"status":"set"`) {
		t.Fatalf("set_day: isErr=%v text=%s", isErr, text)
	}

	// Bob doesn't see Alice's day.
	var bobPage days.Page
	bob.do("GET", "/api/days", nil, &bobPage)
	if len(bobPage.Days) != 0 {
		t.Fatalf("bob sees alice's MCP day: %+v", bobPage)
	}

	text, isErr = callMCPTool(t, ts.URL, tok.Secret, "start_day", map[string]any{"date": "2026-12-06"})
	if isErr || !strings.Contains(text, `"status":"running"`) {
		t.Fatalf("start_day: isErr=%v text=%s", isErr, text)
	}

	// set_day refuses once started.
	_, isErr = callMCPTool(t, ts.URL, tok.Secret, "set_day", map[string]any{
		"date":   "2026-12-06",
		"target": "Overwrite",
	})
	if !isErr {
		t.Errorf("expected set_day on running day to return tool error")
	}

	text, isErr = callMCPTool(t, ts.URL, tok.Secret, "pause_day", map[string]any{"date": "2026-12-06"})
	if isErr || !strings.Contains(text, `"status":"paused"`) {
		t.Fatalf("pause_day: isErr=%v text=%s", isErr, text)
	}

	text, isErr = callMCPTool(t, ts.URL, tok.Secret, "finish_day", map[string]any{
		"date": "2026-12-06",
		"line": "Went smoothly.",
	})
	if isErr || !strings.Contains(text, `"status":"done"`) || !strings.Contains(text, `"line":"Went smoothly."`) {
		t.Fatalf("finish_day: isErr=%v text=%s", isErr, text)
	}

	text, isErr = callMCPTool(t, ts.URL, tok.Secret, "set_line", map[string]any{
		"date": "2026-12-06",
		"line": "Updated reflection.",
	})
	if isErr || !strings.Contains(text, `"line":"Updated reflection."`) {
		t.Fatalf("set_line: isErr=%v text=%s", isErr, text)
	}

	// Roll over a new day to tomorrow.
	_, isErr = callMCPTool(t, ts.URL, tok.Secret, "set_day", map[string]any{
		"date":   "2026-12-07",
		"target": "Read a book",
		"at":     "before_bed",
	})
	if isErr {
		t.Fatalf("set_day 2026-12-07 failed")
	}
	text, isErr = callMCPTool(t, ts.URL, tok.Secret, "roll_day", map[string]any{"date": "2026-12-07"})
	if isErr || !strings.Contains(text, `"status":"rolled"`) || !strings.Contains(text, `"rolled_from":"2026-12-07"`) {
		t.Fatalf("roll_day: isErr=%v text=%s", isErr, text)
	}

	// get_day
	text, isErr = callMCPTool(t, ts.URL, tok.Secret, "get_day", map[string]any{"date": "2026-12-08"})
	if isErr || !strings.Contains(text, `"found":true`) || !strings.Contains(text, `"Read a book"`) {
		t.Fatalf("get_day: isErr=%v text=%s", isErr, text)
	}

	// list_days
	text, isErr = callMCPTool(t, ts.URL, tok.Secret, "list_days", map[string]any{"from": "2026-12-06", "to": "2026-12-08"})
	if isErr || !strings.Contains(text, `"total":3`) || !strings.Contains(text, `"done_count":1`) {
		t.Fatalf("list_days: isErr=%v text=%s", isErr, text)
	}

	// get_thread
	text, isErr = callMCPTool(t, ts.URL, tok.Secret, "get_thread", map[string]any{
		"month": "2026-12",
		"today": "2026-12-08",
	})
	if isErr || !strings.Contains(text, `"on_purpose":1`) || !strings.Contains(text, `"counted":2`) {
		t.Fatalf("get_thread: isErr=%v text=%s", isErr, text)
	}

	// Verify changes are visible via /api/days.
	var alicePage days.Page
	if code := alice.do("GET", "/api/days", nil, &alicePage); code != 200 || len(alicePage.Days) != 3 {
		t.Fatalf("api/days after MCP: %d %+v", code, alicePage)
	}
	_ = time.Second
}

func TestMCPOAuthFlow(t *testing.T) {
	ts := newTestServer(t, func(c *config.Config) {
		c.Demo = true
	})
	alice := newClient(t, ts)
	alice.signup("oauth-alice@example.com")

	// 1. 401 on /mcp advertises resource_metadata in WWW-Authenticate.
	req, _ := http.NewRequest("POST", ts.URL+"/mcp", strings.NewReader(`{"jsonrpc":"2.0","id":1,"method":"ping"}`))
	req.Header.Set("Content-Type", "application/json")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != 401 || !strings.Contains(resp.Header.Get("WWW-Authenticate"), "/.well-known/oauth-protected-resource") {
		t.Fatalf("expected 401 with resource_metadata, got %d %q", resp.StatusCode, resp.Header.Get("WWW-Authenticate"))
	}

	// 2. CORS preflight on /.well-known/oauth-protected-resource and /mcp.
	for _, p := range []string{"/.well-known/oauth-protected-resource", "/oauth/register", "/oauth/token", "/mcp"} {
		optReq, _ := http.NewRequest("OPTIONS", ts.URL+p, nil)
		optResp, err := http.DefaultClient.Do(optReq)
		if err != nil {
			t.Fatal(err)
		}
		optResp.Body.Close()
		if optResp.StatusCode != 204 || optResp.Header.Get("Access-Control-Allow-Origin") != "*" {
			t.Errorf("OPTIONS %s: status=%d cors=%q", p, optResp.StatusCode, optResp.Header.Get("Access-Control-Allow-Origin"))
		}
	}

	// 3. Discovery metadata endpoints.
	var prm struct {
		Resource             string   `json:"resource"`
		AuthorizationServers []string `json:"authorization_servers"`
	}
	if code := alice.do("GET", "/.well-known/oauth-protected-resource", nil, &prm); code != 200 || !strings.HasSuffix(prm.Resource, "/mcp") || len(prm.AuthorizationServers) != 1 {
		t.Fatalf("protected resource metadata: %d %+v", code, prm)
	}
	if code := alice.do("GET", "/.well-known/oauth-protected-resource/mcp", nil, &prm); code != 200 {
		t.Fatalf("protected resource metadata /mcp: %d", code)
	}
	var asm struct {
		AuthorizationEndpoint string `json:"authorization_endpoint"`
		TokenEndpoint         string `json:"token_endpoint"`
		RegistrationEndpoint  string `json:"registration_endpoint"`
	}
	if code := alice.do("GET", "/.well-known/oauth-authorization-server", nil, &asm); code != 200 || asm.TokenEndpoint == "" || asm.RegistrationEndpoint == "" {
		t.Fatalf("auth server metadata: %d %+v", code, asm)
	}

	// 4. Dynamic Client Registration: reject invalid redirect URIs, accept valid ones.
	if code := alice.do("POST", "/oauth/register", map[string]any{
		"client_name":   "Bad",
		"redirect_uris": []string{"http://evil.example.com/callback"},
	}, nil); code != 400 {
		t.Errorf("non-localhost http redirect_uri: %d, want 400", code)
	}
	var reg struct {
		ClientID   string `json:"client_id"`
		ClientName string `json:"client_name"`
	}
	if code := alice.do("POST", "/oauth/register", map[string]any{
		"client_name":   "Claude Code",
		"redirect_uris": []string{"http://127.0.0.1:41234/callback"},
		"grant_types":   []string{"authorization_code", "refresh_token"},
	}, &reg); code != 201 || !strings.HasPrefix(reg.ClientID, "mcp_") {
		t.Fatalf("register client: %d %+v", code, reg)
	}

	// 5. /oauth/authorize rejects unregistered redirect_uri and redirects valid requests to /app/#/mcp-authorize.
	noRedirect := &http.Client{CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	badAuthResp, err := noRedirect.Get(ts.URL + "/oauth/authorize?client_id=" + reg.ClientID + "&redirect_uri=http://127.0.0.1:9999/other")
	if err != nil {
		t.Fatal(err)
	}
	badAuthResp.Body.Close()
	if badAuthResp.StatusCode != 400 {
		t.Errorf("unregistered redirect_uri: %d, want 400", badAuthResp.StatusCode)
	}

	verifier := "test-pkce-verifier-with-enough-entropy-0123456789"
	sum := sha256.Sum256([]byte(verifier))
	challenge := base64.RawURLEncoding.EncodeToString(sum[:])
	authURL := fmt.Sprintf("%s/oauth/authorize?response_type=code&client_id=%s&redirect_uri=%s&code_challenge=%s&code_challenge_method=S256&state=xyz&scope=mcp",
		ts.URL, url.QueryEscape(reg.ClientID), url.QueryEscape("http://127.0.0.1:41234/callback"), url.QueryEscape(challenge))
	authResp, err := noRedirect.Get(authURL)
	if err != nil {
		t.Fatal(err)
	}
	authResp.Body.Close()
	if authResp.StatusCode != 302 || !strings.HasPrefix(authResp.Header.Get("Location"), "/app/#/mcp-authorize?") {
		t.Fatalf("authorize redirect: %d %q", authResp.StatusCode, authResp.Header.Get("Location"))
	}

	// 6. Demo accounts cannot approve OAuth clients; regular user can.
	demo := newClient(t, ts)
	demo.do("POST", "/api/demo", map[string]string{"tz": "UTC"}, nil)
	if code := demo.do("GET", "/api/oauth/client?client_id="+reg.ClientID+"&redirect_uri="+url.QueryEscape("http://127.0.0.1:41234/callback"), nil, nil); code != 403 {
		t.Errorf("demo oauthClient: %d, want 403", code)
	}

	var clientInfo struct {
		ClientName string `json:"client_name"`
	}
	if code := alice.do("GET", "/api/oauth/client?client_id="+reg.ClientID+"&redirect_uri="+url.QueryEscape("http://127.0.0.1:41234/callback"), nil, &clientInfo); code != 200 || clientInfo.ClientName != "Claude Code" {
		t.Fatalf("alice oauthClient: %d %+v", code, clientInfo)
	}

	var approveResp struct {
		RedirectTo string `json:"redirect_to"`
	}
	if code := alice.do("POST", "/api/oauth/approve", map[string]string{
		"client_id":      reg.ClientID,
		"redirect_uri":   "http://127.0.0.1:41234/callback",
		"code_challenge": challenge,
		"state":          "xyz",
		"scope":          "mcp",
	}, &approveResp); code != 200 {
		t.Fatalf("approve: %d", code)
	}
	u, err := url.Parse(approveResp.RedirectTo)
	if err != nil || u.Query().Get("state") != "xyz" || u.Query().Get("code") == "" {
		t.Fatalf("unexpected redirect_to: %q (%v)", approveResp.RedirectTo, err)
	}
	codeVal := u.Query().Get("code")

	// 7. Token exchange: wrong verifier fails (and consumes the code), so approve a fresh code and exchange properly.
	form := url.Values{
		"grant_type":    {"authorization_code"},
		"code":          {codeVal},
		"redirect_uri":  {"http://127.0.0.1:41234/callback"},
		"client_id":     {reg.ClientID},
		"code_verifier": {"wrong-verifier"},
	}
	tokResp, err := http.PostForm(ts.URL+"/oauth/token", form)
	if err != nil {
		t.Fatal(err)
	}
	tokResp.Body.Close()
	if tokResp.StatusCode != 400 {
		t.Errorf("wrong pkce verifier: %d, want 400", tokResp.StatusCode)
	}

	// Approve a second code and exchange with the real verifier.
	if code := alice.do("POST", "/api/oauth/approve", map[string]string{
		"client_id":      reg.ClientID,
		"redirect_uri":   "http://127.0.0.1:41234/callback",
		"code_challenge": challenge,
		"state":          "xyz",
		"scope":          "mcp",
	}, &approveResp); code != 200 {
		t.Fatalf("second approve: %d", code)
	}
	u2, _ := url.Parse(approveResp.RedirectTo)
	form.Set("code", u2.Query().Get("code"))
	form.Set("code_verifier", verifier)
	tokResp2, err := http.PostForm(ts.URL+"/oauth/token", form)
	if err != nil {
		t.Fatal(err)
	}
	var tokenOut struct {
		AccessToken  string `json:"access_token"`
		RefreshToken string `json:"refresh_token"`
		TokenType    string `json:"token_type"`
	}
	_ = json.NewDecoder(tokResp2.Body).Decode(&tokenOut)
	tokResp2.Body.Close()
	if tokResp2.StatusCode != 200 || tokenOut.AccessToken == "" || tokenOut.RefreshToken == "" || tokenOut.TokenType != "Bearer" {
		t.Fatalf("token exchange: %d %+v", tokResp2.StatusCode, tokenOut)
	}

	// 8. Use the OAuth access token on /mcp.
	if code, _ := mcpCall(t, ts.URL, tokenOut.AccessToken, 1, "ping", nil); code != 200 {
		t.Fatalf("mcp ping with oauth token: %d", code)
	}

	// 9. Refresh token rotation keeps a single entry in /api/tokens and invalidates the old access token.
	rtResp, err := http.PostForm(ts.URL+"/oauth/token", url.Values{
		"grant_type":    {"refresh_token"},
		"refresh_token": {tokenOut.RefreshToken},
		"client_id":     {reg.ClientID},
	})
	if err != nil {
		t.Fatal(err)
	}
	var refreshed struct {
		AccessToken  string `json:"access_token"`
		RefreshToken string `json:"refresh_token"`
	}
	_ = json.NewDecoder(rtResp.Body).Decode(&refreshed)
	rtResp.Body.Close()
	if rtResp.StatusCode != 200 || refreshed.AccessToken == "" || refreshed.AccessToken == tokenOut.AccessToken {
		t.Fatalf("refresh: %d %+v", rtResp.StatusCode, refreshed)
	}
	if code, _ := mcpCall(t, ts.URL, tokenOut.AccessToken, 2, "ping", nil); code != 401 {
		t.Errorf("old access token after refresh: %d, want 401", code)
	}
	if code, _ := mcpCall(t, ts.URL, refreshed.AccessToken, 3, "ping", nil); code != 200 {
		t.Errorf("new access token after refresh: %d, want 200", code)
	}

	var listResp struct {
		Tokens []mcp.Token `json:"tokens"`
	}
	alice.do("GET", "/api/tokens", nil, &listResp)
	if len(listResp.Tokens) != 1 || listResp.Tokens[0].Name != "Claude Code" {
		t.Fatalf("expected 1 OAuth token in /api/tokens, got %+v", listResp.Tokens)
	}

	// 10. Revoking in /api/tokens invalidates both the access token and refresh token.
	if code := alice.do("DELETE", fmt.Sprintf("/api/tokens/%d", listResp.Tokens[0].ID), nil, nil); code != 204 {
		t.Fatalf("revoke oauth token: %d", code)
	}
	if code, _ := mcpCall(t, ts.URL, refreshed.AccessToken, 4, "ping", nil); code != 401 {
		t.Errorf("revoked access token: %d, want 401", code)
	}
	rtAfterRevoke, _ := http.PostForm(ts.URL+"/oauth/token", url.Values{
		"grant_type":    {"refresh_token"},
		"refresh_token": {refreshed.RefreshToken},
	})
	rtAfterRevoke.Body.Close()
	if rtAfterRevoke.StatusCode != 400 {
		t.Errorf("refresh after revoke: %d, want 400", rtAfterRevoke.StatusCode)
	}
}
