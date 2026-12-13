package marmot

import (
	"bufio"
	"context"
	"errors"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

const testToken = "sdk-test-token"

var testURL string

func TestMain(m *testing.M) {
	if url := os.Getenv("MARMOT_TEST_URL"); url != "" {
		testURL = url
		os.Exit(m.Run())
	}
	script := os.Getenv("MARMOT_TEST_SERVER")
	if script == "" {
		script, _ = filepath.Abs("../../build/test-server/run")
	}
	cmd := exec.Command(script, "--port", "0", "--token", testToken)
	out, err := cmd.StdoutPipe()
	if err != nil {
		panic(err)
	}
	cmd.Stderr = os.Stderr
	if err := cmd.Start(); err != nil {
		panic(err)
	}
	lines := bufio.NewScanner(out)
	for lines.Scan() {
		if port, ok := strings.CutPrefix(lines.Text(), "listening on "); ok {
			testURL = "http://127.0.0.1:" + strings.TrimSpace(port)
			break
		}
	}
	if testURL == "" {
		panic("the test server stopped before it listened")
	}
	go func() {
		for lines.Scan() {
		}
	}()
	code := m.Run()
	_ = cmd.Process.Signal(os.Interrupt)
	done := make(chan struct{})
	go func() {
		_ = cmd.Wait()
		close(done)
	}()
	select {
	case <-done:
	case <-time.After(10 * time.Second):
		_ = cmd.Process.Kill()
	}
	os.Exit(code)
}

func client() *Client {
	return New(testURL, testToken)
}

func context10s(t *testing.T) context.Context {
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	t.Cleanup(cancel)
	return ctx
}

func TestListsTheServersFromTheConfigurationFile(t *testing.T) {
	ctx := context10s(t)
	if !client().Healthy(ctx) {
		t.Fatal("marmot is not healthy")
	}
	servers, err := client().Servers().List(ctx)
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range servers {
		if s.Name == "lobby" {
			if s.Origin != ServerOriginConfig || s.Port != 25566 {
				t.Fatalf("lobby is %+v", s)
			}
			return
		}
	}
	t.Fatal("lobby is missing")
}

func TestCreatesChangesAndDeletesAServer(t *testing.T) {
	ctx := context10s(t)
	created, err := client().Servers().Create(ctx, CreateServer{Name: "go-game-1", Port: 25621, Template: Ptr("game")})
	if err != nil {
		t.Fatal(err)
	}
	if created.Origin != ServerOriginAPI || created.DesiredState != StateRunning || created.SleepAfterSeconds != 300 {
		t.Fatalf("created %+v", created)
	}
	game := client().Server("go-game-1")
	running, err := game.AwaitRunning(ctx, 100*time.Millisecond)
	if err != nil {
		t.Fatal(err)
	}
	if running.Players == nil || running.Players.Max != 20 {
		t.Fatalf("players %+v", running.Players)
	}
	if changed, err := game.SleepAfter(ctx, "10m"); err != nil || changed.SleepAfterSeconds != 600 {
		t.Fatalf("sleep after 10m: %v %+v", err, changed)
	}
	if changed, err := game.SleepAfter(ctx, "off"); err != nil || changed.SleepAfterSeconds != 0 {
		t.Fatalf("sleep after off: %v %+v", err, changed)
	}
	if err := game.Delete(ctx); err != nil {
		t.Fatal(err)
	}
	if _, err := game.Get(ctx); !errors.Is(err, ErrNotFound) {
		t.Fatalf("expected not found, got %v", err)
	}
}

func TestAServerWokenRightAfterSleepingIsStartingUntilItRuns(t *testing.T) {
	ctx := context10s(t)
	if _, err := client().Servers().Create(ctx, CreateServer{Name: "go-nap", Port: 25623}); err != nil {
		t.Fatal(err)
	}
	nap := client().Server("go-nap")
	if _, err := nap.AwaitRunning(ctx, 100*time.Millisecond); err != nil {
		t.Fatal(err)
	}
	if slept, err := nap.Sleep(ctx); err != nil || slept.Status != ServerStatusStopping {
		t.Fatalf("sleep: %v %+v", err, slept)
	}
	if started, err := nap.Start(ctx); err != nil || started.Status != ServerStatusStarting {
		t.Fatalf("start: %v %+v", err, started)
	}
	if now, err := nap.Get(ctx); err != nil || now.Status == ServerStatusRunning {
		t.Fatalf("right after start: %v %+v", err, now)
	}
	running, err := nap.AwaitRunning(ctx, 100*time.Millisecond)
	if err != nil || running.Status != ServerStatusRunning {
		t.Fatalf("await: %v %+v", err, running)
	}
	if err := nap.Delete(ctx); err != nil {
		t.Fatal(err)
	}
}

func TestRunsCommandsAndReadsTheConsole(t *testing.T) {
	ctx := context10s(t)
	if _, err := client().Servers().Create(ctx, CreateServer{Name: "go-cmd", Port: 25622}); err != nil {
		t.Fatal(err)
	}
	cmd := client().Server("go-cmd")
	if _, err := cmd.AwaitRunning(ctx, 100*time.Millisecond); err != nil {
		t.Fatal(err)
	}
	result, err := cmd.Command(ctx, "list")
	if err != nil || !strings.Contains(result.Output, "players online") {
		t.Fatalf("list: %v %+v", err, result)
	}
	lines, err := cmd.Console(ctx, 2)
	if err != nil || len(lines) != 2 || !strings.Contains(lines[1], "Done") {
		t.Fatalf("console: %v %q", err, lines)
	}
	if restarted, err := cmd.Restart(ctx); err != nil || !restarted.Success {
		t.Fatalf("restart: %v %+v", err, restarted)
	}
	if _, err := cmd.Stop(ctx); err != nil {
		t.Fatal(err)
	}
	if result, err := cmd.Command(ctx, "list"); err != nil || result.Success {
		t.Fatalf("list on a stopped server: %v %+v", err, result)
	}
	if err := cmd.Delete(ctx); err != nil {
		t.Fatal(err)
	}
}

func TestWakesASleepingServer(t *testing.T) {
	ctx := context10s(t)
	if _, err := client().Servers().Create(ctx, CreateServer{Name: "go-sleepy", Port: 25623, State: Ptr(StateAsleep)}); err != nil {
		t.Fatal(err)
	}
	sleepy := client().Server("go-sleepy")
	if woken, err := sleepy.Wake(ctx); err != nil || !woken.Starting {
		t.Fatalf("first wake: %v %+v", err, woken)
	}
	if woken, err := sleepy.Wake(ctx); err != nil || woken.Starting {
		t.Fatalf("second wake: %v %+v", err, woken)
	}
	if asleep, err := sleepy.Sleep(ctx); err != nil || asleep.DesiredState != StateAsleep {
		t.Fatalf("sleep: %v %+v", err, asleep)
	}
	discovery, err := client().Discovery(ctx)
	if err != nil {
		t.Fatal(err)
	}
	found := false
	for _, s := range discovery.Servers {
		if s.Name == "go-sleepy" {
			found = s.State == DiscoveredStateAsleep
		}
	}
	if !found {
		t.Fatalf("discovery does not show go-sleepy asleep: %+v", discovery.Servers)
	}
	if err := sleepy.Delete(ctx); err != nil {
		t.Fatal(err)
	}
}

func TestReportsErrorsWithTheirStatus(t *testing.T) {
	ctx := context10s(t)
	_, err := client().Server("nope").Get(ctx)
	var marmotErr *Error
	if !errors.As(err, &marmotErr) || marmotErr.Status != 404 || !strings.Contains(marmotErr.Message, "nope") {
		t.Fatalf("expected 404 naming nope, got %v", err)
	}
	if _, err := client().Wake(ctx, "nope"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("wake: %v", err)
	}
	if _, err := client().Server("lobby").SleepAfter(ctx, "soon"); !errors.Is(err, ErrInvalidRequest) || !strings.Contains(err.Error(), "sleep-after") {
		t.Fatalf("sleep after soon: %v", err)
	}
	if _, err := client().Servers().Create(ctx, CreateServer{Name: "lobby", Port: 26000}); !errors.Is(err, ErrConflict) {
		t.Fatalf("duplicate: %v", err)
	}
}

func TestRefusesAWrongToken(t *testing.T) {
	ctx := context10s(t)
	stranger := New(testURL, "wrong")
	if _, err := stranger.Node(ctx); !errors.Is(err, ErrUnauthorized) {
		t.Fatalf("expected unauthorized, got %v", err)
	}
	if !stranger.Healthy(ctx) {
		t.Fatal("health needs no token")
	}
}

func TestReadsTheNode(t *testing.T) {
	node, err := client().Node(context10s(t))
	if err != nil || len(node.Templates) != 1 || node.Templates[0] != "game" {
		t.Fatalf("node: %v %+v", err, node)
	}
}

func TestCannotReachAMissingMarmot(t *testing.T) {
	gone := New("http://127.0.0.1:1", "x", WithTimeout(2*time.Second))
	_, err := gone.Node(context10s(t))
	var marmotErr *Error
	if !errors.As(err, &marmotErr) || marmotErr.Status != 0 || !strings.Contains(err.Error(), "could not reach") {
		t.Fatalf("expected an unreachable error, got %v", err)
	}
	if gone.Healthy(context10s(t)) {
		t.Fatal("a missing marmot is not healthy")
	}
}
