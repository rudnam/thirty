package mcp

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"mime"
	"net/http"
	"slices"
	"strings"
	"time"

	"github.com/rudnam/thirty/internal/days"
	"github.com/rudnam/thirty/internal/db"
	"github.com/rudnam/thirty/internal/httpx"
)

var supportedProtocolVersions = []string{
	"2025-06-18",
	"2025-03-26",
	"2024-11-05",
}

const serverInstructions = "Thirty helps you choose one thing each day to do on purpose for 30 minutes, " +
	"and optionally record a one-line reflection afterward. Dates use YYYY-MM-DD format."

// Handler serves the /api/tokens management endpoints, the /mcp Streamable HTTP endpoint,
// and the OAuth 2.1 discovery, registration, authorization, and token endpoints.
type Handler struct {
	tokens       *TokenStore
	days         *days.Store
	version      string
	publicOrigin string
	trustProxy   bool
	oauthLimit   *httpx.RateLimiter
	now          func() time.Time
}

func NewHandler(tokens *TokenStore, daysStore *days.Store, version, publicOrigin string, trustProxy bool) *Handler {
	return &Handler{
		tokens:       tokens,
		days:         daysStore,
		version:      version,
		publicOrigin: strings.TrimSuffix(publicOrigin, "/"),
		trustProxy:   trustProxy,
		oauthLimit:   httpx.NewRateLimiter(20, time.Minute),
		now:          time.Now,
	}
}

func (h *Handler) originFor(r *http.Request) string {
	if h.publicOrigin != "" {
		return h.publicOrigin
	}
	scheme := "http"
	if r.TLS != nil || (h.trustProxy && strings.EqualFold(r.Header.Get("X-Forwarded-Proto"), "https")) {
		scheme = "https"
	}
	return scheme + "://" + r.Host
}

// Register mounts token CRUD routes (behind requireUser), OAuth 2.1 routes, and /mcp.
func (h *Handler) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	mux.Handle("GET /api/tokens", requireUser(httpx.HandlerFunc(h.listTokens)))
	mux.Handle("POST /api/tokens", requireUser(httpx.HandlerFunc(h.createToken)))
	mux.Handle("DELETE /api/tokens/{id}", requireUser(httpx.HandlerFunc(h.deleteToken)))

	mux.Handle("GET /.well-known/oauth-protected-resource", httpx.HandlerFunc(h.protectedResourceMetadata))
	mux.Handle("GET /.well-known/oauth-protected-resource/mcp", httpx.HandlerFunc(h.protectedResourceMetadata))
	mux.Handle("GET /.well-known/oauth-authorization-server", httpx.HandlerFunc(h.authorizationServerMetadata))
	mux.Handle("POST /oauth/register", h.rateLimitedOAuth(h.registerClient))
	mux.HandleFunc("GET /oauth/authorize", h.authorize)
	mux.Handle("POST /oauth/token", h.rateLimitedOAuth(h.tokenEndpoint))
	mux.Handle("GET /api/oauth/client", requireUser(httpx.HandlerFunc(h.oauthClientInfo)))
	mux.Handle("POST /api/oauth/approve", requireUser(httpx.HandlerFunc(h.oauthApprove)))

	mux.HandleFunc("POST /mcp", h.handleMCP)
	mux.HandleFunc("GET /mcp", h.methodNotAllowed)
	mux.HandleFunc("DELETE /mcp", h.methodNotAllowed)
}

func (h *Handler) methodNotAllowed(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Allow", "POST")
	httpx.WriteError(w, http.StatusMethodNotAllowed, "method not allowed")
}

type rpcRequest struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id,omitempty"`
	Method  string          `json:"method"`
	Params  json.RawMessage `json:"params,omitempty"`
}

type rpcResponse struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id,omitempty"`
	Result  any             `json:"result,omitempty"`
	Error   *rpcError       `json:"error,omitempty"`
}

type rpcError struct {
	Code    int    `json:"code"`
	Message string `json:"message"`
}

func writeRPCResult(w http.ResponseWriter, id json.RawMessage, result any) {
	httpx.WriteJSON(w, http.StatusOK, rpcResponse{
		JSONRPC: "2.0",
		ID:      id,
		Result:  result,
	})
}

func writeRPCError(w http.ResponseWriter, status int, id json.RawMessage, code int, msg string) {
	httpx.WriteJSON(w, status, rpcResponse{
		JSONRPC: "2.0",
		ID:      id,
		Error:   &rpcError{Code: code, Message: msg},
	})
}

func (h *Handler) handleMCP(w http.ResponseWriter, r *http.Request) {
	token, _ := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
	userID, err := h.tokens.Authenticate(r.Context(), token)
	if errors.Is(err, db.ErrNotFound) {
		w.Header().Set("WWW-Authenticate", fmt.Sprintf("Bearer resource_metadata=%q", h.originFor(r)+"/.well-known/oauth-protected-resource"))
		httpx.WriteError(w, http.StatusUnauthorized, "valid API token required")
		return
	}
	if err != nil {
		httpx.WriteError(w, http.StatusInternalServerError, "internal error")
		return
	}

	mt, _, _ := mime.ParseMediaType(r.Header.Get("Content-Type"))
	if mt != "application/json" {
		httpx.WriteError(w, http.StatusUnsupportedMediaType, "Content-Type must be application/json")
		return
	}

	var req rpcRequest
	dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, httpx.MaxBody))
	if err := dec.Decode(&req); err != nil {
		var tooBig *http.MaxBytesError
		if errors.As(err, &tooBig) {
			writeRPCError(w, http.StatusRequestEntityTooLarge, nil, -32700, "request too large")
			return
		}
		if errors.Is(err, io.EOF) {
			writeRPCError(w, http.StatusBadRequest, nil, -32700, "empty request")
			return
		}
		writeRPCError(w, http.StatusBadRequest, nil, -32700, "parse error")
		return
	}
	if req.JSONRPC != "2.0" || req.Method == "" {
		writeRPCError(w, http.StatusBadRequest, req.ID, -32600, "invalid JSON-RPC 2.0 request")
		return
	}

	// JSON-RPC notifications omit "id" (or pass null): acknowledge with 202 Accepted.
	if len(req.ID) == 0 || string(req.ID) == "null" {
		w.WriteHeader(http.StatusAccepted)
		return
	}

	switch req.Method {
	case "initialize":
		var params struct {
			ProtocolVersion string `json:"protocolVersion"`
		}
		if len(req.Params) > 0 {
			_ = json.Unmarshal(req.Params, &params)
		}
		proto := "2025-03-26"
		if slices.Contains(supportedProtocolVersions, params.ProtocolVersion) {
			proto = params.ProtocolVersion
		}
		writeRPCResult(w, req.ID, map[string]any{
			"protocolVersion": proto,
			"capabilities":    map[string]any{"tools": map[string]any{}},
			"serverInfo": map[string]any{
				"name":    "thirty",
				"title":   "Thirty",
				"version": h.version,
				// Icons an MCP client may show for this connector (MCP 2025-11-25);
				// clients that predate the field ignore it.
				"icons": []map[string]any{
					{"src": h.originFor(r) + "/icon.svg", "mimeType": "image/svg+xml", "sizes": []string{"any"}},
					{"src": h.originFor(r) + "/icon-192.png", "mimeType": "image/png", "sizes": []string{"192x192"}},
				},
			},
			"instructions": serverInstructions,
		})

	case "ping":
		writeRPCResult(w, req.ID, map[string]any{})

	case "tools/list":
		writeRPCResult(w, req.ID, map[string]any{"tools": toolDefinitions()})

	case "tools/call":
		var params struct {
			Name      string          `json:"name"`
			Arguments json.RawMessage `json:"arguments"`
		}
		if err := json.Unmarshal(req.Params, &params); err != nil || params.Name == "" {
			writeRPCError(w, http.StatusOK, req.ID, -32602, "invalid params")
			return
		}
		res, err := h.callTool(r.Context(), userID, params.Name, params.Arguments)
		if err != nil {
			var te toolError
			if errors.As(err, &te) {
				writeRPCResult(w, req.ID, map[string]any{
					"content": []map[string]any{{"type": "text", "text": te.msg}},
					"isError": true,
				})
				return
			}
			if strings.HasPrefix(err.Error(), "unknown tool:") {
				writeRPCError(w, http.StatusOK, req.ID, -32602, err.Error())
				return
			}
			writeRPCError(w, http.StatusOK, req.ID, -32603, "internal error")
			return
		}
		b, err := json.Marshal(res)
		if err != nil {
			writeRPCError(w, http.StatusOK, req.ID, -32603, "internal error")
			return
		}
		writeRPCResult(w, req.ID, map[string]any{
			"content": []map[string]any{{"type": "text", "text": string(b)}},
			"isError": false,
		})

	default:
		writeRPCError(w, http.StatusOK, req.ID, -32601, "method not found")
	}
}
