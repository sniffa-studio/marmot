package marmot

import (
	"context"
	"net/http"
	"strings"
	"time"
)

// Client talks to one Marmot. API has every operation as it is in the OpenAPI document; the other methods wrap
// them for everyday use.
type Client struct {
	API *API
}

// Option changes how New builds a Client.
type Option func(*transport)

// WithHTTPClient makes the Client send its requests with c.
func WithHTTPClient(c *http.Client) Option {
	return func(t *transport) {
		t.http = c
	}
}

// WithTimeout limits how long one request may take. The default is 30 seconds.
func WithTimeout(d time.Duration) Option {
	return func(t *transport) {
		copied := *t.http
		copied.Timeout = d
		t.http = &copied
	}
}

// New returns a Client for the Marmot API at url, such as http://127.0.0.1:8742, using token as the bearer token.
func New(url, token string, options ...Option) *Client {
	t := &transport{
		base:  strings.TrimRight(url, "/"),
		token: token,
		http:  &http.Client{Timeout: 30 * time.Second},
	}
	for _, option := range options {
		option(t)
	}
	return &Client{API: &API{t: t}}
}

// Ptr returns a pointer to v, for the optional fields of CreateServer and UpdateServer.
func Ptr[T any](v T) *T {
	return &v
}

// Servers lists and creates servers.
func (c *Client) Servers() *Servers {
	return &Servers{api: c.API}
}

// Server returns a handle for the server called name. It does not check that the server exists.
func (c *Client) Server(name string) *ServerHandle {
	return &ServerHandle{api: c.API, Name: name}
}

// Node describes the node Marmot runs on.
func (c *Client) Node(ctx context.Context) (*Node, error) {
	return c.API.GetNode(ctx)
}

// Discovery lists every server with the address a proxy should use.
func (c *Client) Discovery(ctx context.Context) (*Discovery, error) {
	return c.API.Discovery(ctx)
}

// Wake starts the server if it is asleep or stopped.
func (c *Client) Wake(ctx context.Context, server string) (*Woken, error) {
	return c.API.Wake(ctx, Wake{Server: server})
}

// Healthy reports whether Marmot answers at all.
func (c *Client) Healthy(ctx context.Context) bool {
	text, err := c.API.Health(ctx)
	return err == nil && strings.TrimSpace(text) == "ok"
}

// Servers lists and creates servers.
type Servers struct {
	api *API
}

// List returns every server, from the configuration file and from the API.
func (s *Servers) List(ctx context.Context) ([]Server, error) {
	list, err := s.api.ListServers(ctx)
	if err != nil {
		return nil, err
	}
	return list.Servers, nil
}

// Create stores a new server. Marmot starts it within a few seconds unless its state is stopped or asleep.
func (s *Servers) Create(ctx context.Context, server CreateServer) (*Server, error) {
	return s.api.CreateServer(ctx, server)
}

// ServerHandle works on one server.
type ServerHandle struct {
	api  *API
	Name string
}

func (h *ServerHandle) Get(ctx context.Context) (*Server, error) {
	return h.api.GetServer(ctx, h.Name)
}

func (h *ServerHandle) Update(ctx context.Context, change UpdateServer) (*Server, error) {
	return h.api.UpdateServer(ctx, h.Name, change)
}

func (h *ServerHandle) Start(ctx context.Context) (*Server, error) {
	return h.Update(ctx, UpdateServer{State: Ptr(StateRunning)})
}

func (h *ServerHandle) Stop(ctx context.Context) (*Server, error) {
	return h.Update(ctx, UpdateServer{State: Ptr(StateStopped)})
}

// Sleep stops the server the way sleep-after does, so a wake starts it again.
func (h *ServerHandle) Sleep(ctx context.Context) (*Server, error) {
	return h.Update(ctx, UpdateServer{State: Ptr(StateAsleep)})
}

// SleepAfter sets how long the server may stay empty before it goes to sleep, like 10m, or off.
func (h *ServerHandle) SleepAfter(ctx context.Context, duration string) (*Server, error) {
	return h.Update(ctx, UpdateServer{SleepAfter: Ptr(duration)})
}

func (h *ServerHandle) Wake(ctx context.Context) (*Woken, error) {
	return h.api.Wake(ctx, Wake{Server: h.Name})
}

func (h *ServerHandle) Restart(ctx context.Context) (*CommandResult, error) {
	return h.api.RestartServer(ctx, h.Name)
}

// Command runs a console command over RCON. A command the server could not run comes back with Success false.
func (h *ServerHandle) Command(ctx context.Context, command string) (*CommandResult, error) {
	return h.api.RunCommand(ctx, h.Name, Command{Command: command})
}

// Console returns the last lines of the server log, oldest first.
func (h *ServerHandle) Console(ctx context.Context, lines int) ([]string, error) {
	console, err := h.api.GetConsole(ctx, h.Name, &lines)
	if err != nil {
		return nil, err
	}
	return console.Lines, nil
}

func (h *ServerHandle) Delete(ctx context.Context) error {
	return h.api.DeleteServer(ctx, h.Name)
}

// AwaitRunning asks every interval until the server runs, fails or ctx ends.
func (h *ServerHandle) AwaitRunning(ctx context.Context, interval time.Duration) (*Server, error) {
	ticker := time.NewTicker(interval)
	defer ticker.Stop()
	for {
		server, err := h.Get(ctx)
		if err != nil {
			return nil, err
		}
		switch server.Status {
		case ServerStatusRunning:
			return server, nil
		case ServerStatusFailed:
			message := "no reason given"
			if server.Message != nil {
				message = *server.Message
			}
			return nil, &Error{Message: h.Name + " failed to start: " + message}
		}
		select {
		case <-ctx.Done():
			return nil, &Error{Message: h.Name + " is not running yet: " + ctx.Err().Error(), cause: ctx.Err()}
		case <-ticker.C:
		}
	}
}
