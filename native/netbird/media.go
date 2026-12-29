package netbirdandroid

import (
	"context"
	"crypto/subtle"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"strconv"
	"strings"
	"time"
)

const mediaPath = "/test-media"

type MediaServer struct {
	server  *http.Server
	cancel  context.CancelFunc
	address string
}

func (s *MediaServer) Address() string { return s.address }

func (s *MediaServer) Close() error {
	if s == nil {
		return nil
	}
	if s.cancel != nil {
		s.cancel()
	}
	if s.server != nil {
		return s.server.Close()
	}
	return nil
}

func (c *Client) ServeMedia(address, ticket string) (*MediaServer, error) {
	if c == nil || c.inner == nil {
		return nil, fmt.Errorf("client is not initialized")
	}
	if err := validateMediaAddress(address); err != nil {
		return nil, err
	}
	if !validMediaTicket(ticket) {
		return nil, fmt.Errorf("invalid media ticket")
	}
	return serveMedia(address, ticket, c.inner.DialContext)
}

func serveMedia(address, ticket string, dial func(context.Context, string, string) (net.Conn, error)) (*MediaServer, error) {
	if err := validateMediaAddress(address); err != nil {
		return nil, err
	}
	if !validMediaTicket(ticket) || dial == nil {
		return nil, fmt.Errorf("invalid media configuration")
	}
	listener, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return nil, err
	}
	handler := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Cache-Control", "no-store")
		query, err := url.ParseQuery(r.URL.RawQuery)
		if err != nil || r.URL.Path != mediaPath || len(query) != 1 || len(query["ticket"]) != 1 ||
			subtle.ConstantTimeCompare([]byte(query.Get("ticket")), []byte(ticket)) != 1 {
			http.NotFound(w, r)
			return
		}
		if r.Method != http.MethodGet && r.Method != http.MethodHead {
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		if r.Header.Get("Range") != "" && !strings.HasPrefix(r.Header.Get("Range"), "bytes=") {
			http.Error(w, "invalid range", http.StatusBadRequest)
			return
		}
		out, err := http.NewRequestWithContext(r.Context(), r.Method, "http://netbird-peer"+mediaPath, nil)
		if err != nil {
			http.Error(w, "request failed", http.StatusBadGateway)
			return
		}
		out.Header.Set("Authorization", "Bearer "+ticket)
		for _, name := range []string{"Range", "If-Range"} {
			if value := r.Header.Get(name); value != "" {
				out.Header.Set(name, value)
			}
		}
		transport := &http.Transport{
			DialContext: func(_ context.Context, network, _ string) (net.Conn, error) {
				ctx, cancel := context.WithTimeout(out.Context(), 15*time.Second)
				defer cancel()
				return dial(ctx, network, address)
			},
			DisableKeepAlives:     true,
			ResponseHeaderTimeout: 15 * time.Second,
		}
		response, err := transport.RoundTrip(out)
		if err != nil {
			http.Error(w, "media peer unavailable", http.StatusBadGateway)
			return
		}
		defer response.Body.Close()
		if response.StatusCode != http.StatusOK && response.StatusCode != http.StatusPartialContent &&
			response.StatusCode != http.StatusRequestedRangeNotSatisfiable {
			http.Error(w, "media peer rejected request", http.StatusBadGateway)
			return
		}
		for _, name := range []string{"Accept-Ranges", "Content-Length", "Content-Range", "Content-Type", "ETag", "Last-Modified"} {
			if value := response.Header.Get(name); value != "" {
				w.Header().Set(name, value)
			}
		}
		w.WriteHeader(response.StatusCode)
		if r.Method != http.MethodHead {
			if _, err := io.Copy(w, response.Body); err != nil {
				panic(http.ErrAbortHandler)
			}
		}
	})
	ctx, cancel := context.WithCancel(context.Background())
	server := &http.Server{
		Handler:           handler,
		BaseContext:       func(net.Listener) context.Context { return ctx },
		ReadHeaderTimeout: 5 * time.Second,
		MaxHeaderBytes:    8 * 1024,
	}
	go func() { _ = server.Serve(listener) }()
	return &MediaServer{server: server, cancel: cancel,
		address: "http://" + listener.Addr().String() + mediaPath + "?ticket=" + url.QueryEscape(ticket)}, nil
}

func validateMediaAddress(address string) error {
	host, port, err := net.SplitHostPort(address)
	if err != nil {
		return fmt.Errorf("invalid media peer address")
	}
	ip, err := netip.ParseAddr(host)
	if err != nil {
		return fmt.Errorf("media peer must be a NetBird overlay IP")
	}
	if !netip.MustParsePrefix("100.64.0.0/10").Contains(ip) {
		return fmt.Errorf("media peer must be a NetBird overlay IP")
	}
	portNumber, err := strconv.Atoi(port)
	if err != nil {
		return fmt.Errorf("invalid media peer port")
	}
	if portNumber < 1 || portNumber > 65535 {
		return fmt.Errorf("invalid media peer port")
	}
	return nil
}

func validMediaTicket(ticket string) bool {
	if len(ticket) != 43 {
		return false
	}
	for _, value := range ticket {
		if value >= 'a' && value <= 'z' {
			continue
		}
		if value >= 'A' && value <= 'Z' {
			continue
		}
		if value >= '0' && value <= '9' {
			continue
		}
		if value == '_' || value == '-' {
			continue
		}
		return false
	}
	return true
}
