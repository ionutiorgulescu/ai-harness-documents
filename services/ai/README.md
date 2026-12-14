# ai-gateway

Python model gateway: the stateless service between the Java service and the language models.
See [ADR 0002](../../docs/adr/0002-stack-and-service-split.md) for its role and
[ADR 0003](../../docs/adr/0003-switchable-model-provider.md) for the providers.

```bash
pnpm ai:dev      # from the repository root: start on http://127.0.0.1:8101 using .env

cd services/ai
uv sync          # create .venv and install the locked dependencies
uv run pytest    # tests
uv run ruff check . && uv run ruff format --check . && uv run mypy && uv run lint-imports
```

Configuration comes from environment variables, validated at start-up by
[`config.py`](src/ai_gateway/config.py). The variables and their defaults are listed in the
repository's [`.env.example`](../../.env.example).

Logs are human-readable in a terminal and one JSON object per line otherwise (Docker, CI).
