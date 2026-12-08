package mcp

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"database/sql"
	"encoding/base64"
	"encoding/json"
	"errors"
	"io"
	"mime"
	"net/http"
	"net/url"
	"slices"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/lib/pq"
	"github.com/rudnam/thirty/internal/account"
	"github.com/rudnam/thirty/internal/db"
	"github.com/rudnam/thirty/internal/httpx"
)

const (
	oauthCodeTTL         = 5 * time.Minute
	oauthAccessTokenTTL  = 24 * time.Hour
	oauthRefreshTokenTTL = 90 * 24 * time.Hour
	maxRedirectURIs      = 10
	maxClientNameLen     = 64
)

func (h *Handler) rateLimitedOAuth(fn httpx.HandlerFunc) httpx.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) error {
		if !h.oauthLimit.Allow(httpx.ClientIP(r, h.trustProxy), h.now()) {
			return httpx.Errorf(http.StatusTooManyRequests, "too many attempts; wait a minute and try again")
		}
		return fn(w, r)
	}
}

func (h *Handler) protectedResourceMetadata(w http.ResponseWriter, r *http.Request) error {
	origin := h.originFor(r)
	httpx.WriteJSON(w, http.StatusOK, map[string]any{
		"resource":                 origin + "/mcp",
		"authorization_servers":    []string{origin},
		"bearer_methods_supported": []string{"header"},
		"scopes_supported":         []string{"mcp"},
	})
	return nil
}

func (h *Handler) authorizationServerMetadata(w http.ResponseWriter, r *http.Request) error {
	origin := h.originFor(r)
	httpx.WriteJSON(w, http.StatusOK, map[string]any{
		"issuer":                                origin,
		"authorization_endpoint":                origin + "/oauth/authorize",
		"token_endpoint":                        origin + "/oauth/token",
		"registration_endpoint":                 origin + "/oauth/register",
		"response_types_supported":              []string{"code"},
		"grant_types_supported":                 []string{"authorization_code", "refresh_token"},
		"token_endpoint_auth_methods_supported": []string{"none", "client_secret_post"},
		"code_challenge_methods_supported":      []string{"S256"},
		"scopes_supported":                      []string{"mcp"},
	})
	return nil
}

func validRedirectURI(raw string) bool {
	u, err := url.Parse(raw)
	if err != nil || u.Scheme == "" {
		return false
	}
	scheme := strings.ToLower(u.Scheme)
	if scheme == "javascript" || scheme == "data" {
		return false
	}
	if scheme == "http" {
		host := strings.ToLower(u.Hostname())
		if host != "localhost" && host != "127.0.0.1" && host != "::1" {
			return false
		}
	}
	return true
}

func randomToken(prefix string, nbytes int) (string, error) {
	b := make([]byte, nbytes)
	if _, err := rand.Read(b); err != nil {
		return "", err
	}
	return prefix + base64.RawURLEncoding.EncodeToString(b), nil
}

func decodeChallenge(s string) ([]byte, bool) {
	b, err := base64.RawURLEncoding.DecodeString(s)
	if err != nil || len(b) != sha256.Size {
		return nil, false
	}
	return b, true
}

func (h *Handler) registerClient(w http.ResponseWriter, r *http.Request) error {
	mt, _, _ := mime.ParseMediaType(r.Header.Get("Content-Type"))
	if mt != "application/json" {
		return httpx.Errorf(http.StatusUnsupportedMediaType, "Content-Type must be application/json")
	}
	var in struct {
		ClientName   string   `json:"client_name"`
		RedirectURIs []string `json:"redirect_uris"`
	}
	dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, httpx.MaxBody))
	if err := dec.Decode(&in); err != nil {
		return httpx.Errorf(http.StatusBadRequest, "invalid JSON")
	}
	if len(in.RedirectURIs) == 0 || len(in.RedirectURIs) > maxRedirectURIs {
		return httpx.Errorf(http.StatusBadRequest, "redirect_uris must have 1 to %d entries", maxRedirectURIs)
	}
	for _, uri := range in.RedirectURIs {
		if !validRedirectURI(uri) {
			return httpx.Errorf(http.StatusBadRequest, "invalid redirect_uri")
		}
	}
	name := strings.TrimSpace(in.ClientName)
	if name == "" {
		name = "MCP client"
	} else if utf8.RuneCountInString(name) > maxClientNameLen {
		runes := []rune(name)
		name = string(runes[:maxClientNameLen])
	}
	clientID, err := randomToken("mcp_", 16)
	if err != nil {
		return err
	}
	if _, err := h.tokens.db.ExecContext(r.Context(),
		`INSERT INTO oauth_clients (client_id, client_name, redirect_uris) VALUES ($1, $2, $3)`,
		clientID, name, pq.Array(in.RedirectURIs)); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusCreated, map[string]any{
		"client_id":                  clientID,
		"client_name":                name,
		"redirect_uris":              in.RedirectURIs,
		"grant_types":                []string{"authorization_code", "refresh_token"},
		"response_types":             []string{"code"},
		"token_endpoint_auth_method": "none",
	})
	return nil
}

type oauthClient struct {
	ClientID     string
	ClientName   string
	RedirectURIs []string
}

func (s *TokenStore) lookupOAuthClient(ctx context.Context, clientID string) (oauthClient, error) {
	var c oauthClient
	err := s.db.QueryRowContext(ctx,
		`SELECT client_id, client_name, redirect_uris FROM oauth_clients WHERE client_id = $1`,
		clientID).Scan(&c.ClientID, &c.ClientName, pq.Array(&c.RedirectURIs))
	if errors.Is(err, sql.ErrNoRows) {
		return c, db.ErrNotFound
	}
	return c, err
}

func appendQueryParams(rawURI string, params map[string]string) string {
	u, err := url.Parse(rawURI)
	if err != nil {
		return rawURI
	}
	q := u.Query()
	for k, v := range params {
		if v != "" {
			q.Set(k, v)
		}
	}
	u.RawQuery = q.Encode()
	return u.String()
}

func (h *Handler) authorize(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query()
	clientID := q.Get("client_id")
	redirectURI := q.Get("redirect_uri")
	if clientID == "" || redirectURI == "" {
		httpx.WriteError(w, http.StatusBadRequest, "client_id and redirect_uri are required")
		return
	}
	client, err := h.tokens.lookupOAuthClient(r.Context(), clientID)
	if errors.Is(err, db.ErrNotFound) || !slices.Contains(client.RedirectURIs, redirectURI) {
		httpx.WriteError(w, http.StatusBadRequest, "unknown client or redirect_uri")
		return
	}
	if err != nil {
		httpx.WriteError(w, http.StatusInternalServerError, "internal error")
		return
	}

	state := q.Get("state")
	if q.Get("response_type") != "code" || q.Get("code_challenge_method") != "S256" {
		http.Redirect(w, r, appendQueryParams(redirectURI, map[string]string{
			"error": "invalid_request",
			"state": state,
		}), http.StatusFound)
		return
	}
	if _, ok := decodeChallenge(q.Get("code_challenge")); !ok {
		http.Redirect(w, r, appendQueryParams(redirectURI, map[string]string{
			"error": "invalid_request",
			"state": state,
		}), http.StatusFound)
		return
	}

	out := url.Values{}
	out.Set("client_id", clientID)
	out.Set("redirect_uri", redirectURI)
	out.Set("code_challenge", q.Get("code_challenge"))
	if state != "" {
		out.Set("state", state)
	}
	if scope := q.Get("scope"); scope != "" {
		out.Set("scope", scope)
	}
	http.Redirect(w, r, "/app/#/mcp-authorize?"+out.Encode(), http.StatusFound)
}

func (h *Handler) oauthClientInfo(w http.ResponseWriter, r *http.Request) error {
	if err := account.NotInDemo(r); err != nil {
		return err
	}
	q := r.URL.Query()
	clientID := q.Get("client_id")
	redirectURI := q.Get("redirect_uri")
	client, err := h.tokens.lookupOAuthClient(r.Context(), clientID)
	if errors.Is(err, db.ErrNotFound) || !slices.Contains(client.RedirectURIs, redirectURI) {
		return httpx.Errorf(http.StatusBadRequest, "unknown client or redirect_uri")
	}
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]any{
		"client_id":    client.ClientID,
		"client_name":  client.ClientName,
		"redirect_uri": redirectURI,
	})
	return nil
}

func (h *Handler) oauthApprove(w http.ResponseWriter, r *http.Request) error {
	if err := account.NotInDemo(r); err != nil {
		return err
	}
	var in struct {
		ClientID      string `json:"client_id"`
		RedirectURI   string `json:"redirect_uri"`
		CodeChallenge string `json:"code_challenge"`
		State         string `json:"state"`
		Scope         string `json:"scope"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	client, err := h.tokens.lookupOAuthClient(r.Context(), in.ClientID)
	if errors.Is(err, db.ErrNotFound) || !slices.Contains(client.RedirectURIs, in.RedirectURI) {
		return httpx.Errorf(http.StatusBadRequest, "unknown client or redirect_uri")
	}
	if err != nil {
		return err
	}
	challenge, ok := decodeChallenge(in.CodeChallenge)
	if !ok {
		return httpx.Errorf(http.StatusBadRequest, "invalid code_challenge")
	}

	code, err := randomToken("mc_", 32)
	if err != nil {
		return err
	}
	sum := sha256.Sum256([]byte(code))
	expires := h.now().Add(oauthCodeTTL)
	_, _ = h.tokens.db.ExecContext(r.Context(), `DELETE FROM oauth_codes WHERE expires_at <= now()`)
	if _, err := h.tokens.db.ExecContext(r.Context(), `
		INSERT INTO oauth_codes (code_hash, client_id, user_id, redirect_uri, code_challenge, scope, expires_at)
		VALUES ($1, $2, $3, $4, $5, $6, $7)`,
		sum[:], client.ClientID, account.UserFrom(r).ID, in.RedirectURI, challenge, in.Scope, expires); err != nil {
		return err
	}

	redirectTo := appendQueryParams(in.RedirectURI, map[string]string{
		"code":  code,
		"state": in.State,
	})
	httpx.WriteJSON(w, http.StatusOK, map[string]string{"redirect_to": redirectTo})
	return nil
}

func writeOAuthError(w http.ResponseWriter, code, desc string) {
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Pragma", "no-cache")
	httpx.WriteJSON(w, http.StatusBadRequest, map[string]string{
		"error":             code,
		"error_description": desc,
	})
}

func (h *Handler) tokenEndpoint(w http.ResponseWriter, r *http.Request) error {
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Pragma", "no-cache")

	mt, _, _ := mime.ParseMediaType(r.Header.Get("Content-Type"))
	var grantType, code, redirectURI, clientID, codeVerifier, refreshToken string
	switch mt {
	case "application/x-www-form-urlencoded":
		r.Body = http.MaxBytesReader(w, r.Body, httpx.MaxBody)
		if err := r.ParseForm(); err != nil {
			writeOAuthError(w, "invalid_request", "invalid form body")
			return nil
		}
		grantType = r.Form.Get("grant_type")
		code = r.Form.Get("code")
		redirectURI = r.Form.Get("redirect_uri")
		clientID = r.Form.Get("client_id")
		codeVerifier = r.Form.Get("code_verifier")
		refreshToken = r.Form.Get("refresh_token")
	case "application/json":
		var in struct {
			GrantType    string `json:"grant_type"`
			Code         string `json:"code"`
			RedirectURI  string `json:"redirect_uri"`
			ClientID     string `json:"client_id"`
			CodeVerifier string `json:"code_verifier"`
			RefreshToken string `json:"refresh_token"`
		}
		dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, httpx.MaxBody))
		if err := dec.Decode(&in); err != nil && !errors.Is(err, io.EOF) {
			writeOAuthError(w, "invalid_request", "invalid JSON")
			return nil
		}
		grantType = in.GrantType
		code = in.Code
		redirectURI = in.RedirectURI
		clientID = in.ClientID
		codeVerifier = in.CodeVerifier
		refreshToken = in.RefreshToken
	default:
		writeOAuthError(w, "invalid_request", "unsupported Content-Type")
		return nil
	}

	switch grantType {
	case "authorization_code":
		if code == "" || redirectURI == "" || clientID == "" || codeVerifier == "" {
			writeOAuthError(w, "invalid_request", "code, redirect_uri, client_id, and code_verifier are required")
			return nil
		}
		codeHash := sha256.Sum256([]byte(code))
		var storedClientID, storedRedirectURI, scope string
		var userID int64
		var challenge []byte
		err := h.tokens.db.QueryRowContext(r.Context(), `
			DELETE FROM oauth_codes
			WHERE code_hash = $1 AND expires_at > now()
			RETURNING client_id, user_id, redirect_uri, code_challenge, scope`,
			codeHash[:]).Scan(&storedClientID, &userID, &storedRedirectURI, &challenge, &scope)
		if errors.Is(err, sql.ErrNoRows) {
			writeOAuthError(w, "invalid_grant", "invalid or expired authorization code")
			return nil
		}
		if err != nil {
			return err
		}
		verifierHash := sha256.Sum256([]byte(codeVerifier))
		if storedClientID != clientID || storedRedirectURI != redirectURI || subtle.ConstantTimeCompare(verifierHash[:], challenge) != 1 {
			writeOAuthError(w, "invalid_grant", "authorization code verification failed")
			return nil
		}
		client, err := h.tokens.lookupOAuthClient(r.Context(), clientID)
		if err != nil {
			return err
		}

		now := h.now()
		tokenID, accessToken, err := h.tokens.createOAuthToken(r.Context(), userID, clientID, client.ClientName, now.Add(oauthAccessTokenTTL))
		if err != nil {
			return err
		}
		newRefresh, err := randomToken("thirty_rt_", 32)
		if err != nil {
			return err
		}
		rtHash := sha256.Sum256([]byte(newRefresh))
		if _, err := h.tokens.db.ExecContext(r.Context(), `
			INSERT INTO oauth_refresh_tokens (token_hash, client_id, user_id, token_id, scope, expires_at)
			VALUES ($1, $2, $3, $4, $5, $6)`,
			rtHash[:], clientID, userID, tokenID, scope, now.Add(oauthRefreshTokenTTL)); err != nil {
			return err
		}
		httpx.WriteJSON(w, http.StatusOK, map[string]any{
			"access_token":  accessToken,
			"token_type":    "Bearer",
			"expires_in":    int(oauthAccessTokenTTL.Seconds()),
			"refresh_token": newRefresh,
			"scope":         scope,
		})
		return nil

	case "refresh_token":
		if refreshToken == "" {
			writeOAuthError(w, "invalid_request", "refresh_token is required")
			return nil
		}
		rtHash := sha256.Sum256([]byte(refreshToken))
		var storedClientID, scope string
		var userID, tokenID int64
		err := h.tokens.db.QueryRowContext(r.Context(), `
			DELETE FROM oauth_refresh_tokens
			WHERE token_hash = $1 AND expires_at > now()
			RETURNING client_id, user_id, token_id, scope`,
			rtHash[:]).Scan(&storedClientID, &userID, &tokenID, &scope)
		if errors.Is(err, sql.ErrNoRows) {
			writeOAuthError(w, "invalid_grant", "invalid or expired refresh token")
			return nil
		}
		if err != nil {
			return err
		}
		if clientID != "" && clientID != storedClientID {
			writeOAuthError(w, "invalid_grant", "client_id mismatch")
			return nil
		}
		now := h.now()
		accessToken, err := h.tokens.rotateOAuthToken(r.Context(), tokenID, userID, now.Add(oauthAccessTokenTTL))
		if errors.Is(err, db.ErrNotFound) {
			writeOAuthError(w, "invalid_grant", "token has been revoked")
			return nil
		}
		if err != nil {
			return err
		}
		newRefresh, err := randomToken("thirty_rt_", 32)
		if err != nil {
			return err
		}
		newRTHash := sha256.Sum256([]byte(newRefresh))
		if _, err := h.tokens.db.ExecContext(r.Context(), `
			INSERT INTO oauth_refresh_tokens (token_hash, client_id, user_id, token_id, scope, expires_at)
			VALUES ($1, $2, $3, $4, $5, $6)`,
			newRTHash[:], storedClientID, userID, tokenID, scope, now.Add(oauthRefreshTokenTTL)); err != nil {
			return err
		}
		httpx.WriteJSON(w, http.StatusOK, map[string]any{
			"access_token":  accessToken,
			"token_type":    "Bearer",
			"expires_in":    int(oauthAccessTokenTTL.Seconds()),
			"refresh_token": newRefresh,
			"scope":         scope,
		})
		return nil

	default:
		writeOAuthError(w, "unsupported_grant_type", "grant_type must be authorization_code or refresh_token")
		return nil
	}
}
