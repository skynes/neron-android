package netbirdandroid

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"crypto/tls"
	"crypto/x509"
	"encoding/hex"
	"fmt"
	"io"
	"math/big"
	"net/http"
	"time"
)

type MCPHandler interface {
	Respond(body string) string
}

type MCPServer struct {
	server *http.Server
	pin    string
}

func (s *MCPServer) Pin() string { return s.pin }
func (s *MCPServer) Close() error { return s.server.Close() }

func (c *Client) ServeMCP(token string, handler MCPHandler) (*MCPServer, error) {
	if c == nil || c.inner == nil || len(token) != 43 || handler == nil {
		return nil, fmt.Errorf("invalid MCP configuration")
	}
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return nil, err
	}
	cert := &x509.Certificate{SerialNumber: big.NewInt(1), NotBefore: time.Now().Add(-time.Hour),
		NotAfter: time.Now().AddDate(1, 0, 0), DNSNames: []string{"neronos.internal"},
		KeyUsage: x509.KeyUsageDigitalSignature, ExtKeyUsage: []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth}}
	der, err := x509.CreateCertificate(rand.Reader, cert, cert, &key.PublicKey, key)
	if err != nil {
		return nil, err
	}
	listener, err := c.inner.ListenTCP(":9843")
	if err != nil {
		return nil, err
	}
	busy := make(chan struct{}, 1)
	serve := func(w http.ResponseWriter, req *http.Request) {
		w.Header().Set("Cache-Control", "no-store")
		if req.Method != "POST" || req.URL.RequestURI() != "/mcp" || req.Header.Get("Origin") != "" ||
			subtle.ConstantTimeCompare([]byte(req.Header.Get("Authorization")), []byte("Bearer "+token)) != 1 {
			w.WriteHeader(http.StatusForbidden)
			return
		}
		select {
		case busy <- struct{}{}:
			defer func() { <-busy }()
		default:
			w.WriteHeader(http.StatusConflict)
			return
		}
		body, err := io.ReadAll(http.MaxBytesReader(w, req.Body, 4096))
		if err != nil {
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		result := handler.Respond(string(body))
		if result == "" || len(result) > 524288 {
			w.WriteHeader(http.StatusServiceUnavailable)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		io.WriteString(w, result)
	}
	server := &http.Server{Handler: http.HandlerFunc(serve), ReadTimeout: 5 * time.Second,
		WriteTimeout: 8 * time.Second, IdleTimeout: 10 * time.Second, MaxHeaderBytes: 4096}
	config := &tls.Config{MinVersion: tls.VersionTLS13, Certificates: []tls.Certificate{{Certificate: [][]byte{der}, PrivateKey: key}}}
	go server.Serve(tls.NewListener(listener, config))
	pin := sha256.Sum256(der)
	return &MCPServer{server: server, pin: hex.EncodeToString(pin[:])}, nil
}
