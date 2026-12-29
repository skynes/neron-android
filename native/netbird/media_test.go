package netbirdandroid

import (
	"context"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

func TestServeMediaForwardsTicketAndRange(t *testing.T) {
	ticket := strings.Repeat("t", 43)
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != mediaPath {
			t.Errorf("path = %q", r.URL.Path)
		}
		if r.Header.Get("Authorization") != "Bearer "+ticket {
			t.Error("media ticket was not forwarded")
		}
		if r.Header.Get("Range") != "bytes=1-3" {
			t.Errorf("range = %q", r.Header.Get("Range"))
		}
		w.Header().Set("Content-Range", "bytes 1-3/6")
		w.Header().Set("Content-Type", "video/mp4")
		w.WriteHeader(http.StatusPartialContent)
		_, _ = w.Write([]byte("bcd"))
	}))
	defer upstream.Close()
	upstreamAddress := strings.TrimPrefix(upstream.URL, "http://")
	peerAddress := "100.64.0.2:47918"
	server, err := serveMedia(peerAddress, ticket, func(ctx context.Context, network, address string) (net.Conn, error) {
		if address != peerAddress {
			t.Errorf("dial target = %q", address)
		}
		return (&net.Dialer{}).DialContext(ctx, network, upstreamAddress)
	})
	if err != nil {
		t.Fatal(err)
	}
	defer server.Close()
	request, err := http.NewRequest(http.MethodGet, server.Address(), nil)
	if err != nil {
		t.Fatal(err)
	}
	request.Header.Set("Range", "bytes=1-3")
	response, err := http.DefaultClient.Do(request)
	if err != nil {
		t.Fatal(err)
	}
	defer response.Body.Close()
	if response.StatusCode != http.StatusPartialContent {
		t.Fatalf("status = %d", response.StatusCode)
	}
	if response.Header.Get("Content-Range") != "bytes 1-3/6" {
		t.Fatalf("content-range = %q", response.Header.Get("Content-Range"))
	}
	body, err := io.ReadAll(response.Body)
	if err != nil || string(body) != "bcd" {
		t.Fatalf("body = %q, err = %v", body, err)
	}
}

func TestMediaCancelDial(t *testing.T) {
	for _, action := range []string{"disconnect", "revoke"} {
		t.Run(action, func(t *testing.T) {
			started, stopped, release := make(chan struct{}), make(chan struct{}), make(chan struct{})
			defer close(release)
			server, err := serveMedia("100.64.0.2:47918", strings.Repeat("t", 43), func(ctx context.Context, network, address string) (net.Conn, error) {
				close(started)
				select {
				case <-ctx.Done():
					close(stopped)
				case <-release:
				}
				return nil, context.Canceled
			})
			if err != nil {
				t.Fatal(err)
			}
			defer server.Close()
			ctx, cancel := context.WithCancel(t.Context())
			defer cancel()
			request, err := http.NewRequestWithContext(ctx, http.MethodGet, server.Address(), nil)
			if err != nil {
				t.Fatal(err)
			}
			go func() {
				if response, err := http.DefaultClient.Do(request); err == nil {
					response.Body.Close()
				}
			}()
			select {
			case <-started:
			case <-time.After(2 * time.Second):
				t.Fatal("dial did not start")
			}
			if action == "disconnect" {
				cancel()
			} else if err := server.Close(); err != nil {
				t.Fatal(err)
			}
			select {
			case <-stopped:
			case <-time.After(2 * time.Second):
				t.Fatal("peer dial still running")
			}
		})
	}
}

func testMediaServer(t *testing.T, handler http.HandlerFunc) *MediaServer {
	t.Helper()
	peer := httptest.NewServer(handler)
	t.Cleanup(peer.Close)
	server, err := serveMedia("100.64.0.2:47918", strings.Repeat("t", 43), func(ctx context.Context, network, address string) (net.Conn, error) {
		return (&net.Dialer{}).DialContext(ctx, network, peer.Listener.Addr().String())
	})
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { server.Close() })
	return server
}

func TestMediaTruncatedStream(t *testing.T) {
	server := testMediaServer(t, func(w http.ResponseWriter, r *http.Request) {
		_, _ = io.WriteString(w, strings.Repeat("x", 32768))
		w.(http.Flusher).Flush()
		panic(http.ErrAbortHandler)
	})
	response, err := http.Get(server.Address())
	if err != nil {
		t.Fatal(err)
	}
	defer response.Body.Close()
	if count, err := io.Copy(io.Discard, response.Body); count == 0 || err == nil {
		t.Fatalf("truncated body: bytes = %d, err = %v", count, err)
	}
}

func TestMediaRevokeStream(t *testing.T) {
	stopped := make(chan struct{})
	server := testMediaServer(t, func(w http.ResponseWriter, r *http.Request) {
		_, _ = io.WriteString(w, strings.Repeat("x", 32768))
		w.(http.Flusher).Flush()
		select {
		case <-r.Context().Done():
			close(stopped)
		case <-time.After(5 * time.Second):
		}
	})
	client := &http.Client{Timeout: 4 * time.Second}
	response, err := client.Get(server.Address())
	if err != nil {
		t.Fatal(err)
	}
	defer response.Body.Close()
	if err := server.Close(); err != nil {
		t.Fatal(err)
	}
	select {
	case <-stopped:
	case <-time.After(2 * time.Second):
		t.Fatal("peer stream not canceled")
	}
	if _, err := io.Copy(io.Discard, response.Body); err == nil {
		t.Fatal("revoked stream ended successfully")
	}
	if next, err := client.Get(server.Address()); err == nil {
		next.Body.Close()
		t.Fatal("revoked URL still reachable")
	}
}

func TestMediaNoFallback(t *testing.T) {
	var calls atomic.Int32
	redirect := testMediaServer(t, func(w http.ResponseWriter, r *http.Request) {
		calls.Add(1)
		w.Header().Set("Location", "/other")
		w.WriteHeader(http.StatusFound)
	})
	unavailable, err := serveMedia("100.64.0.2:47918", strings.Repeat("t", 43), func(ctx context.Context, network, address string) (net.Conn, error) {
		calls.Add(1)
		if network != "tcp" || address != "100.64.0.2:47918" {
			t.Errorf("unexpected dial: %s %s", network, address)
		}
		return nil, context.DeadlineExceeded
	})
	if err != nil {
		t.Fatal(err)
	}
	defer unavailable.Close()
	for _, server := range []*MediaServer{redirect, unavailable} {
		response, err := http.Get(server.Address())
		if err != nil {
			t.Fatal(err)
		}
		response.Body.Close()
		if response.StatusCode != http.StatusBadGateway || response.Header.Get("Location") != "" || calls.Swap(0) != 1 {
			t.Fatalf("expected a single attempt and 502, got %s", response.Status)
		}
	}
}

func TestServeMediaRejectsInvalidTicketAndPath(t *testing.T) {
	ticket := strings.Repeat("t", 43)
	server, err := serveMedia("100.64.0.2:47918", ticket, func(context.Context, string, string) (net.Conn, error) {
		return nil, context.DeadlineExceeded
	})
	if err != nil {
		t.Fatal(err)
	}
	defer server.Close()
	base := strings.TrimSuffix(server.Address(), mediaPath+"?ticket="+ticket)
	for _, path := range []string{mediaPath, "/other?ticket=" + ticket, mediaPath + "?ticket=wrong", mediaPath + "?ticket=" + ticket + "&url=x"} {
		response, err := http.Get(base + path)
		if err != nil {
			t.Fatal(err)
		}
		response.Body.Close()
		if response.StatusCode != http.StatusNotFound {
			t.Errorf("path %q returned %d", path, response.StatusCode)
		}
	}
}

func TestMediaAddressRequiresNetBirdOverlay(t *testing.T) {
	for _, address := range []string{"127.0.0.1:47918", "example.com:47918", "100.64.0.2:0"} {
		if err := validateMediaAddress(address); err == nil {
			t.Errorf("accepted %q", address)
		}
	}
	if err := validateMediaAddress("100.64.0.2:47918"); err != nil {
		t.Fatal(err)
	}
}
