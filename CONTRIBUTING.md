# Contributing

Issues and pull requests are welcome.

- Describe what you changed and how to test it.
- Commit messages and pull request titles follow [Conventional Commits](https://www.conventionalcommits.org),
  for example `fix: keep a sleeping server asleep after a restart`.
- `./gradlew build` builds Marmot and the Velocity plugin and runs the tests (Java 25, Docker for
  a few of them).
- After changing `api/openapi.yaml`, run `python3 tools/sdk/generate.py` and commit the
  regenerated SDK code. The SDK tests run against a real Marmot API, see [docs/sdk.md](docs/sdk.md).
- `tools/e2e/run.sh` runs Marmot, Velocity, Paper servers and bots on your machine (Docker, about
  ten minutes).

`main` is published from the repository Marmot is developed in, so a merged pull request shows up
in the history as a new commit rather than as a merge.
