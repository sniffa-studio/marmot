package main

import (
	"context"
	"errors"
	"fmt"
	"log"
	"os"
	"strconv"
	"time"

	marmot "github.com/sniffa-studio/marmot/sdk/go"
)

func env(name, fallback string) string {
	if value := os.Getenv(name); value != "" {
		return value
	}
	return fallback
}

func main() {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Minute)
	defer cancel()
	name := env("MARMOT_SERVER", "example-1")
	port, err := strconv.Atoi(env("MARMOT_PORT", "25600"))
	if err != nil {
		log.Fatal(err)
	}
	client := marmot.New(env("MARMOT_URL", "http://127.0.0.1:8742"), os.Getenv("MARMOT_TOKEN"))

	_, err = client.Servers().Create(ctx, marmot.CreateServer{
		Name:     name,
		Port:     port,
		Template: marmot.Ptr(env("MARMOT_TEMPLATE", "minigame")),
	})
	switch {
	case errors.Is(err, marmot.ErrConflict):
		if _, err := client.Server(name).Start(ctx); err != nil {
			log.Fatal(err)
		}
		fmt.Println(name, "exists already, starting it")
	case err != nil:
		log.Fatal(err)
	default:
		fmt.Println("created", name)
	}

	server := client.Server(name)
	if _, err := server.AwaitRunning(ctx, time.Second); err != nil {
		log.Fatal(err)
	}
	fmt.Println(name, "is running")
	result, err := server.Command(ctx, "list")
	if err != nil {
		log.Fatal(err)
	}
	fmt.Println("list:", result.Output)
	if _, err := server.Sleep(ctx); err != nil {
		log.Fatal(err)
	}
	fmt.Println(name, "is asleep, wake it with POST /v1/wake or a join through the proxy")
}
