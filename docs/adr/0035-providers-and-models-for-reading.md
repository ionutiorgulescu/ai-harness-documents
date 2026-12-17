# 0035. Reading through Ollama's qwen3.5:9b by default, or Claude Sonnet 5.5

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

[0003](0003-switchable-model-provider.md) made the provider a setting of the gateway: Ollama on
this machine, or the Claude API. Phase 6 needs a vision model for each
([0034](0034-reading-documents-with-a-vision-model.md)). The development machine is a Mac with
24 GB of memory, which also runs Docker (Postgres, Keycloak, LocalStack), the API and a browser.
Versions follow [0013](0013-version-policy.md).

## Options considered

Local, through Ollama, each tried on the same made-up SPECIMEN ID card (five fields):

1. **qwen3.8:27b** (18 GB). Read all five fields right, in about 71 seconds; it took most of the
   machine's memory, so it doesn't fit next to everything else.
2. **qwen3.5:9b** (7.6 GB). Read all five fields right, the same answer twice, in 4 to 7 seconds.
3. **Other small vision models** (molmo3, d3, mimo-v2.6). Not tried: their descriptions aim at
   spatial reasoning, decisions or coding, not reading text from documents.

Through the Claude API:

1. **Claude Opus 5.5** (`claude-opus-5-5`). The most accurate; about twice the price.
2. **Claude Sonnet 5.5** (`claude-sonnet-5-5`). About half Opus's price per token, reads
   documents well.
3. **Claude Haiku 5.5** (`claude-haiku-5-5`). Much cheaper; more fields likely "not read".

## Decision

- **Ollama with `qwen3.5:9b` is the default.** Ollama runs on the host, outside Docker, so it can
  use the Mac's GPU.
- **Claude Sonnet 5.5** (`claude-sonnet-5-5`) when the provider is set to Claude and a key is in
  `.env`.
- The model of each provider is a setting too, so changing it is configuration and a new ADR,
  not code.
- Tests and CI use a fake provider; neither Ollama nor a key is needed there.

## Why

`qwen3.5:9b` read the test card as well as the 27B model, ten times faster, in a third of the
memory. Sonnet 5.5 is the cost and accuracy balance chosen for the Claude side; the documents are
synthetic, so the extra accuracy of Opus isn't worth twice the price here.

## Trade-offs accepted

- One card is not a measurement: the evals (phase 11) compare providers and models on many
  generated documents ([0003](0003-switchable-model-provider.md)).
- Ollama refuses to force JSON output for these models ("structured output is unavailable"), so
  the gateway takes the JSON out of the text and checks it itself. Claude can be held to a JSON
  schema; the gateway checks its answers the same way.
- A model in Ollama is a moving tag: the gateway records the model's digest with each reading, so
  a change shows.

## Consequences

- With the Claude provider, documents leave this machine. Only synthetic documents are used
  ([0012](0012-personal-data-posture.md)); with real data, the provider stays Ollama.
- A Claude refusal or an unreachable provider is an error for that document, retried by the
  worker, never a guess. Before that, the API's server-side fallback retries a declined request
  on another Claude model in the same call; the reading then records the model that answered.
- Claude is called without a temperature (current models refuse one that isn't the default),
  with adaptive thinking at medium effort.
- The README says how to install Ollama and pull the model.

## Revisit when

The evals show a provider or model reading clearly worse than another, or a smaller local model
reads as well.
