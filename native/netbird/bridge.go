package netbirdandroid

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"path/filepath"
	"strings"
	"time"

	netbird "github.com/netbirdio/netbird/client/embed"
)

const defaultTimeout = 45 * time.Second

// Client is the small Android-facing wrapper around the Desktop embedded
// NetBird API. Its exported surface contains only gomobile-friendly values.
// It does not expose context.Context, net.Conn, io.Writer or NetBird structs.
type Client struct {
	inner *netbird.Client
}

// New creates a userspace NetBird client. Config and state stay under dataDir,
// which must be an app-private directory supplied by the Android host.
func New(deviceName, managementURL, setupKey, dataDir string) (*Client, error) {
	deviceName = strings.TrimSpace(deviceName)
	managementURL = strings.TrimSpace(managementURL)
	dataDir = strings.TrimSpace(dataDir)
	if deviceName == "" || managementURL == "" || dataDir == "" {
		return nil, fmt.Errorf("deviceName, managementURL and dataDir are required")
	}

	inner, err := netbird.New(netbird.Options{
		DeviceName:          deviceName,
		SetupKey:            strings.TrimSpace(setupKey),
		ManagementURL:       managementURL,
		LogOutput:           io.Discard,
		LogLevel:            "info",
		ConfigPath:          filepath.Join(dataDir, "config.json"),
		StatePath:           filepath.Join(dataDir, "state.json"),
		DisableClientRoutes: false,
		DisableIPv6:         true,
	})
	if err != nil {
		return nil, fmt.Errorf("create embedded NetBird client: %w", err)
	}
	return &Client{inner: inner}, nil
}

// Start starts the embedded userspace peer and waits until the engine is up
// or startup fails. timeoutSeconds <= 0 uses the safe default.
func (c *Client) Start(timeoutSeconds int) error {
	if c == nil || c.inner == nil {
		return fmt.Errorf("client is not initialized")
	}
	timeout := defaultTimeout
	if timeoutSeconds > 0 {
		timeout = time.Duration(timeoutSeconds) * time.Second
	}
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()
	if err := c.inner.Start(ctx); err != nil {
		return fmt.Errorf("start embedded NetBird client: %w", err)
	}
	return nil
}

// Stop stops the embedded userspace peer. timeoutSeconds <= 0 uses the safe
// default.
func (c *Client) Stop(timeoutSeconds int) error {
	if c == nil || c.inner == nil {
		return nil
	}
	timeout := defaultTimeout
	if timeoutSeconds > 0 {
		timeout = time.Duration(timeoutSeconds) * time.Second
	}
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()
	if err := c.inner.Stop(ctx); err != nil {
		return fmt.Errorf("stop embedded NetBird client: %w", err)
	}
	return nil
}

// Status returns a stable JSON object instead of exposing NetBird's internal
// peer.FullStatus type to gomobile.
func (c *Client) Status() string {
	if c == nil || c.inner == nil {
		return `{"state":"unavailable","mode":"embedded-netstack","error":"client_not_initialized"}`
	}
	full, err := c.inner.Status()
	if err != nil {
		return `{"state":"error","mode":"embedded-netstack","error":"status_unavailable"}`
	}
	payload := map[string]interface{}{
		"state":               "starting",
		"mode":                "embedded-netstack",
		"peerId":              full.LocalPeerState.PubKey,
		"netbirdIp":           full.LocalPeerState.IP,
		"management":          full.ManagementState.URL,
		"managementConnected": full.ManagementState.Connected,
	}
	if full.ManagementState.Connected && full.LocalPeerState.IP != "" {
		payload["state"] = "connected"
	}
	encoded, err := json.Marshal(payload)
	if err != nil {
		return `{"state":"error","mode":"embedded-netstack","error":"status_serialization_failed"}`
	}
	return string(encoded)
}
