// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.

package marmot

import "time"

// asleep is stopped because nobody played for sleep-after; a wake or a change to running starts it again
type State string

const (
	StateRunning State = "running"
	StateStopped State = "stopped"
	StateAsleep  State = "asleep"
)

type ServerOrigin string

const (
	ServerOriginConfig ServerOrigin = "config"
	ServerOriginAPI    ServerOrigin = "api"
)

type ServerStatus string

const (
	ServerStatusStarting ServerStatus = "starting"
	ServerStatusRunning  ServerStatus = "running"
	ServerStatusStopping ServerStatus = "stopping"
	ServerStatusStopped  ServerStatus = "stopped"
	ServerStatusFailed   ServerStatus = "failed"
)

type DiscoveredState string

const (
	DiscoveredStateRunning  DiscoveredState = "running"
	DiscoveredStateStarting DiscoveredState = "starting"
	DiscoveredStateStopped  DiscoveredState = "stopped"
	DiscoveredStateAsleep   DiscoveredState = "asleep"
	DiscoveredStateFailed   DiscoveredState = "failed"
)

type Problem struct {
	Error string `json:"error"`
}

type CreateServer struct {
	Name  string  `json:"name"`
	Image *string `json:"image,omitempty"`
	// The server software, as itzg/minecraft-server or itzg/mc-proxy understand it
	Type     *string           `json:"type,omitempty"`
	Version  *string           `json:"version,omitempty"`
	Port     int               `json:"port"`
	MemoryMB *int              `json:"memoryMb,omitempty"`
	Env      map[string]string `json:"env,omitempty"`
	State    *State            `json:"state,omitempty"`
	RCON     *bool             `json:"rcon,omitempty"`
	// Defaults to port + 10000
	RCONPort *int `json:"rconPort,omitempty"`
	// Listen on every interface in online mode instead of on 127.0.0.1 behind a proxy
	Exposed  *bool    `json:"exposed,omitempty"`
	Template *string  `json:"template,omitempty"`
	Layers   []string `json:"layers,omitempty"`
	// Stop the server after it was empty this long, like 45s, 10m or 1h30m, or off
	SleepAfter *string `json:"sleepAfter,omitempty"`
}

type UpdateServer struct {
	State    *State            `json:"state,omitempty"`
	MemoryMB *int              `json:"memoryMb,omitempty"`
	Env      map[string]string `json:"env,omitempty"`
	// Stop the server after it was empty this long, like 45s, 10m or 1h30m, or off
	SleepAfter *string `json:"sleepAfter,omitempty"`
}

type Players struct {
	Online int `json:"online"`
	Max    int `json:"max"`
}

type Server struct {
	Name         string            `json:"name"`
	Origin       ServerOrigin      `json:"origin"`
	Image        string            `json:"image"`
	Type         string            `json:"type"`
	Version      string            `json:"version"`
	Port         int               `json:"port"`
	RCONPort     int               `json:"rconPort"`
	MemoryMB     int               `json:"memoryMb"`
	Env          map[string]string `json:"env"`
	DesiredState State             `json:"desiredState"`
	Status       ServerStatus      `json:"status"`
	Message      *string           `json:"message,omitempty"`
	Template     *string           `json:"template,omitempty"`
	Proxy        bool              `json:"proxy"`
	Exposed      bool              `json:"exposed"`
	CPUPercent   *float64          `json:"cpuPercent,omitempty"`
	MemoryUsedMB *int64            `json:"memoryUsedMb,omitempty"`
	Players      *Players          `json:"players,omitempty"`
	// 0 when the server never goes to sleep
	SleepAfterSeconds int64      `json:"sleepAfterSeconds"`
	ReportedAt        *time.Time `json:"reportedAt,omitempty"`
}

type ServerList struct {
	Servers []Server `json:"servers"`
}

type Command struct {
	Command string `json:"command"`
}

type CommandResult struct {
	Success bool   `json:"success"`
	Output  string `json:"output"`
}

type Console struct {
	Lines []string `json:"lines"`
}

type Wake struct {
	Server string  `json:"server"`
	Player *string `json:"player,omitempty"`
	UUID   *string `json:"uuid,omitempty"`
}

type Woken struct {
	Server   string `json:"server"`
	Starting bool   `json:"starting"`
}

type Capacity struct {
	FreeDiskMB        *int64   `json:"freeDiskMb,omitempty"`
	TotalDiskMB       *int64   `json:"totalDiskMb,omitempty"`
	AvailableMemoryMB *int64   `json:"availableMemoryMb,omitempty"`
	TotalMemoryMB     *int64   `json:"totalMemoryMb,omitempty"`
	CPUPercent        *float64 `json:"cpuPercent,omitempty"`
}

type Node struct {
	Node      string    `json:"node"`
	Network   string    `json:"network"`
	Servers   int       `json:"servers"`
	Templates []string  `json:"templates,omitempty"`
	Capacity  *Capacity `json:"capacity,omitempty"`
}

type Discovered struct {
	Name string `json:"name"`
	// The template the server is made from, servers of one template stand in for each other
	Group *string         `json:"group,omitempty"`
	State DiscoveredState `json:"state"`
	// The server answers status pings and takes players
	Ready       bool   `json:"ready"`
	Proxy       bool   `json:"proxy"`
	Players     int    `json:"players"`
	MaxPlayers  int    `json:"maxPlayers"`
	Address     string `json:"address"`
	HostAddress string `json:"hostAddress"`
}

type Discovery struct {
	Node    string       `json:"node"`
	Servers []Discovered `json:"servers"`
}
