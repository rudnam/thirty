// Package mcp provides a Streamable HTTP Model Context Protocol server (/mcp)
// authenticated by personal API tokens managed through /api/tokens.
package mcp

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"database/sql"
	"encoding/base64"
	"errors"
	"net/http"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/thirty/internal/account"
	"github.com/rudnam/thirty/internal/db"
	"github.com/rudnam/thirty/internal/httpx"
)

const (
	maxTokenNameLen = 64
	maxTokensPerUser = 20
	tokenPrefix     = "thirty_"
)

// Token is a personal API token's metadata (the secret is never stored or returned after creation).
type Token struct {
	ID         int64      `json:"id"`
	Name       string     `json:"name"`
	Prefix     string     `json:"prefix"`
	CreatedAt  time.Time  `json:"created_at"`
	LastUsedAt *time.Time `json:"last_used_at"`
}

// CreatedToken is returned once when a token is created and includes the plaintext secret.
type CreatedToken struct {
	Token
	Secret string `json:"token"`
}

// TokenStore manages personal API tokens in PostgreSQL. Every query is scoped by userID.
type TokenStore struct{ db *sql.DB }

func NewTokenStore(conn *sql.DB) *TokenStore { return &TokenStore{db: conn} }

// List returns all API tokens owned by userID, newest first.
func (s *TokenStore) List(ctx context.Context, userID int64) ([]Token, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT id, name, token_prefix, created_at, last_used_at
		FROM api_tokens
		WHERE user_id = $1
		ORDER BY created_at DESC, id DESC`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []Token{}
	for rows.Next() {
		var t Token
		if err := rows.Scan(&t.ID, &t.Name, &t.Prefix, &t.CreatedAt, &t.LastUsedAt); err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

// Create validates name, enforces the per-user token cap, and stores a new hashed token.
func (s *TokenStore) Create(ctx context.Context, userID int64, name string) (CreatedToken, error) {
	name = strings.TrimSpace(name)
	if name == "" || utf8.RuneCountInString(name) > maxTokenNameLen {
		return CreatedToken{}, httpx.Errorf(http.StatusBadRequest, "token name must be 1 to %d characters", maxTokenNameLen)
	}
	var count int
	if err := s.db.QueryRowContext(ctx, `SELECT count(*) FROM api_tokens WHERE user_id = $1 AND oauth_client_id IS NULL`, userID).Scan(&count); err != nil {
		return CreatedToken{}, err
	}
	if count >= maxTokensPerUser {
		return CreatedToken{}, httpx.Errorf(http.StatusBadRequest, "you can have at most %d API tokens", maxTokensPerUser)
	}
	rawBytes := make([]byte, 32)
	if _, err := rand.Read(rawBytes); err != nil {
		return CreatedToken{}, err
	}
	secret := tokenPrefix + base64.RawURLEncoding.EncodeToString(rawBytes)
	sum := sha256.Sum256([]byte(secret))
	prefix := secret[:12]

	var t Token
	err := s.db.QueryRowContext(ctx, `
		INSERT INTO api_tokens (user_id, name, token_hash, token_prefix)
		VALUES ($1, $2, $3, $4)
		RETURNING id, name, token_prefix, created_at, last_used_at`,
		userID, name, sum[:], prefix).Scan(&t.ID, &t.Name, &t.Prefix, &t.CreatedAt, &t.LastUsedAt)
	if err != nil {
		return CreatedToken{}, err
	}
	return CreatedToken{Token: t, Secret: secret}, nil
}

// Delete revokes a token owned by userID. Returns db.ErrNotFound if it does not exist or belongs to someone else.
func (s *TokenStore) Delete(ctx context.Context, userID, id int64) error {
	res, err := s.db.ExecContext(ctx, `DELETE FROM api_tokens WHERE id = $1 AND user_id = $2`, id, userID)
	if err != nil {
		return err
	}
	n, err := res.RowsAffected()
	if err != nil {
		return err
	}
	if n == 0 {
		return db.ErrNotFound
	}
	return nil
}

// createOAuthToken stores a time-limited OAuth access token in api_tokens so it
// appears in Settings and can be revoked there.
func (s *TokenStore) createOAuthToken(ctx context.Context, userID int64, clientID, name string, expiresAt time.Time) (int64, string, error) {
	rawBytes := make([]byte, 32)
	if _, err := rand.Read(rawBytes); err != nil {
		return 0, "", err
	}
	secret := tokenPrefix + base64.RawURLEncoding.EncodeToString(rawBytes)
	sum := sha256.Sum256([]byte(secret))
	prefix := secret[:12]

	var id int64
	err := s.db.QueryRowContext(ctx, `
		INSERT INTO api_tokens (user_id, name, token_hash, token_prefix, expires_at, oauth_client_id)
		VALUES ($1, $2, $3, $4, $5, $6)
		RETURNING id`,
		userID, name, sum[:], prefix, expiresAt, clientID).Scan(&id)
	return id, secret, err
}

// rotateOAuthToken replaces the secret and expiry of an existing OAuth access token.
func (s *TokenStore) rotateOAuthToken(ctx context.Context, tokenID, userID int64, expiresAt time.Time) (string, error) {
	rawBytes := make([]byte, 32)
	if _, err := rand.Read(rawBytes); err != nil {
		return "", err
	}
	secret := tokenPrefix + base64.RawURLEncoding.EncodeToString(rawBytes)
	sum := sha256.Sum256([]byte(secret))
	prefix := secret[:12]

	res, err := s.db.ExecContext(ctx, `
		UPDATE api_tokens
		SET token_hash = $1, token_prefix = $2, expires_at = $3
		WHERE id = $4 AND user_id = $5`,
		sum[:], prefix, expiresAt, tokenID, userID)
	if err != nil {
		return "", err
	}
	n, err := res.RowsAffected()
	if err != nil {
		return "", err
	}
	if n == 0 {
		return "", db.ErrNotFound
	}
	return secret, nil
}

// Authenticate verifies rawToken and returns its owning userID, or db.ErrNotFound.
func (s *TokenStore) Authenticate(ctx context.Context, rawToken string) (int64, error) {
	if rawToken == "" {
		return 0, db.ErrNotFound
	}
	sum := sha256.Sum256([]byte(rawToken))
	var tokenID, userID int64
	err := s.db.QueryRowContext(ctx,
		`SELECT id, user_id FROM api_tokens WHERE token_hash = $1 AND (expires_at IS NULL OR expires_at > now())`, sum[:]).Scan(&tokenID, &userID)
	if errors.Is(err, sql.ErrNoRows) {
		return 0, db.ErrNotFound
	}
	if err != nil {
		return 0, err
	}
	_, _ = s.db.ExecContext(ctx, `UPDATE api_tokens SET last_used_at = now() WHERE id = $1`, tokenID)
	return userID, nil
}

// ---------- Token HTTP handlers ----------

func (h *Handler) listTokens(w http.ResponseWriter, r *http.Request) error {
	if err := account.NotInDemo(r); err != nil {
		return err
	}
	tokens, err := h.tokens.List(r.Context(), account.UserFrom(r).ID)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]any{"tokens": tokens})
	return nil
}

func (h *Handler) createToken(w http.ResponseWriter, r *http.Request) error {
	if err := account.NotInDemo(r); err != nil {
		return err
	}
	var in struct {
		Name string `json:"name"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	created, err := h.tokens.Create(r.Context(), account.UserFrom(r).ID, in.Name)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusCreated, created)
	return nil
}

func (h *Handler) deleteToken(w http.ResponseWriter, r *http.Request) error {
	if err := account.NotInDemo(r); err != nil {
		return err
	}
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil || id <= 0 {
		return httpx.Errorf(http.StatusBadRequest, "invalid token id")
	}
	if err := h.tokens.Delete(r.Context(), account.UserFrom(r).ID, id); errors.Is(err, db.ErrNotFound) {
		return httpx.Errorf(http.StatusNotFound, "not found")
	} else if err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
