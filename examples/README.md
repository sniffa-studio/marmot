# Examples

Each example creates a server from a template, waits until it runs, runs `list` on it and puts it to sleep.
Run one more time and it starts the existing server again.

| Variable | Default |
|---|---|
| `MARMOT_URL` | `http://127.0.0.1:8742` |
| `MARMOT_TOKEN` | none |
| `MARMOT_TEMPLATE` | `minigame` |
| `MARMOT_SERVER` | `example-1` |
| `MARMOT_PORT` | `25600` |

- Java: `./gradlew :sdk-java:jar`, then `java -cp sdk/java/build/libs/marmot-sdk-0.1.0.jar examples/java/Example.java`
- TypeScript (Node 22.18 or newer): `cd sdk/typescript && npm ci && npm run build && cd ../../examples/typescript && npm install && npm start`
- Go: `cd examples/go && go run .`
