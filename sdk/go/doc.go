// Package marmot is a client for the Marmot API, which runs Minecraft servers in Docker from a YAML file or a
// REST API and puts empty servers to sleep.
//
//	client := marmot.New("http://127.0.0.1:8742", token)
//	server, err := client.Servers().Create(ctx, marmot.CreateServer{Name: "game-1", Port: 25600, Template: marmot.Ptr("game")})
//	result, err := client.Server("game-1").Command(ctx, "list")
package marmot
