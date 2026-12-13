// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.

package marmot

import (
	"context"
	"net/url"
	"strconv"
)

// API has one method per operation of the Marmot API. Client wraps it in a friendlier shape.
type API struct {
	t *transport
}

// Health: Liveness of the Marmot process
func (a *API) Health(ctx context.Context) (string, error) {
	query := url.Values{}
	var text string
	_, err := a.t.send(ctx, "GET", "/healthz", query, nil, []int{200}, &text)
	return text, err
}

// OpenAPI: This document as JSON
func (a *API) OpenAPI(ctx context.Context) (map[string]any, error) {
	query := url.Values{}
	var doc map[string]any
	_, err := a.t.send(ctx, "GET", "/v1/openapi.json", query, nil, []int{200}, &doc)
	return doc, err
}

// Metrics: Prometheus metrics of Marmot itself
func (a *API) Metrics(ctx context.Context) (string, error) {
	query := url.Values{}
	var text string
	_, err := a.t.send(ctx, "GET", "/metrics", query, nil, []int{200}, &text)
	return text, err
}

// GetNode: The node Marmot runs on
func (a *API) GetNode(ctx context.Context) (*Node, error) {
	query := url.Values{}
	var result Node
	if _, err := a.t.send(ctx, "GET", "/v1/node", query, nil, []int{200}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// ListServers: Every server of this node, from the configuration file and from the API
func (a *API) ListServers(ctx context.Context) (*ServerList, error) {
	query := url.Values{}
	var result ServerList
	if _, err := a.t.send(ctx, "GET", "/v1/servers", query, nil, []int{200}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// CreateServer: Create a server
func (a *API) CreateServer(ctx context.Context, body CreateServer) (*Server, error) {
	query := url.Values{}
	var result Server
	if _, err := a.t.send(ctx, "POST", "/v1/servers", query, body, []int{201}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// GetServer: One server
func (a *API) GetServer(ctx context.Context, name string) (*Server, error) {
	query := url.Values{}
	var result Server
	if _, err := a.t.send(ctx, "GET", "/v1/servers/"+url.PathEscape(name), query, nil, []int{200}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// UpdateServer: Start or stop a server, or change its memory, environment or sleep time
func (a *API) UpdateServer(ctx context.Context, name string, body UpdateServer) (*Server, error) {
	query := url.Values{}
	var result Server
	if _, err := a.t.send(ctx, "PATCH", "/v1/servers/"+url.PathEscape(name), query, body, []int{200}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// DeleteServer: Delete a server created through the API
func (a *API) DeleteServer(ctx context.Context, name string) error {
	query := url.Values{}
	_, err := a.t.send(ctx, "DELETE", "/v1/servers/"+url.PathEscape(name), query, nil, []int{204}, nil)
	return err
}

// RestartServer: Restart a running server
func (a *API) RestartServer(ctx context.Context, name string) (*CommandResult, error) {
	query := url.Values{}
	var result CommandResult
	if _, err := a.t.send(ctx, "POST", "/v1/servers/"+url.PathEscape(name)+"/restart", query, nil, []int{200, 409}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// RunCommand: Run a console command over RCON
func (a *API) RunCommand(ctx context.Context, name string, body Command) (*CommandResult, error) {
	query := url.Values{}
	var result CommandResult
	if _, err := a.t.send(ctx, "POST", "/v1/servers/"+url.PathEscape(name)+"/command", query, body, []int{200, 409}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// GetConsole: The last lines of the server log
func (a *API) GetConsole(ctx context.Context, name string, lines *int) (*Console, error) {
	query := url.Values{}
	if lines != nil {
		query.Set("lines", strconv.Itoa(*lines))
	}
	var result Console
	if _, err := a.t.send(ctx, "GET", "/v1/servers/"+url.PathEscape(name)+"/console", query, nil, []int{200}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// Wake: Start a stopped server because a player wants to join it
func (a *API) Wake(ctx context.Context, body Wake) (*Woken, error) {
	query := url.Values{}
	var result Woken
	if _, err := a.t.send(ctx, "POST", "/v1/wake", query, body, []int{200, 202}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}

// Discovery: Every server with the address a proxy should use for it
func (a *API) Discovery(ctx context.Context) (*Discovery, error) {
	query := url.Values{}
	var result Discovery
	if _, err := a.t.send(ctx, "GET", "/v1/discovery", query, nil, []int{200}, &result); err != nil {
		return nil, err
	}
	return &result, nil
}
