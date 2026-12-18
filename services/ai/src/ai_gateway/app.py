"""Composition root: builds the FastAPI app from validated settings and wires its parts."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from http import HTTPStatus

import anthropic
import httpx2
from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException

import ai_gateway
from ai_gateway.api import checking, health, reading
from ai_gateway.api.problems import problem
from ai_gateway.config import Settings
from ai_gateway.log import get_logger
from ai_gateway.reading.providers import Claude, Fake, Ollama, Provider

log = get_logger(__name__)


def create_app(settings: Settings) -> FastAPI:
    """A factory instead of a module-level `app`, so tests build apps with their own settings."""

    # The provider holds one HTTP client for the life of the app, closed at shutdown (a NestJS
    # provider with onApplicationShutdown). Built here, not at start-up, so a test can call the
    # app directly.
    provider = _provider(settings)

    @asynccontextmanager
    async def lifespan(_app: FastAPI) -> AsyncIterator[None]:
        # Code before `yield` runs at start-up, after it at shutdown (like NestJS
        # onApplicationBootstrap / onApplicationShutdown).
        log.info(
            "gateway started",
            version=ai_gateway.__version__,
            provider=settings.ai_provider,
            model=settings.model,
        )
        yield
        await provider.aclose()
        log.info("gateway stopped")

    app = FastAPI(
        title="Model gateway",
        version=ai_gateway.__version__,
        lifespan=lifespan,
        # The API contract is the hand-written contracts/ai-gateway.openapi.yaml (step 1.8),
        # so FastAPI's generated spec and docs UI are turned off.
        openapi_url=None,
    )
    app.state.settings = settings
    app.state.provider = provider
    app.include_router(health.router)
    app.include_router(reading.router)
    app.include_router(checking.router)

    @app.exception_handler(RequestValidationError)
    async def bad_request(_request: Request, _error: RequestValidationError) -> JSONResponse:
        # A missing or malformed part: the contract's 400 problem, not FastAPI's own 422 body.
        return problem(400, "Bad request", "A part is missing or isn't as described.")

    @app.exception_handler(HTTPException)
    async def http_error(_request: Request, error: HTTPException) -> JSONResponse:
        # Errors raised before our code runs (a malformed multipart body, an unknown path) in
        # the same problem format as ours.
        return problem(
            error.status_code,
            HTTPStatus(error.status_code).phrase,
            str(error.detail),
            headers=error.headers,  # e.g. a 405's Allow header
        )

    return app


def _provider(settings: Settings) -> Provider:
    timeout = settings.ai_read_timeout_seconds
    match settings.ai_provider:
        case "ollama":
            client = httpx2.AsyncClient(base_url=str(settings.ollama_url), timeout=timeout)
            return Ollama(client, settings.ollama_model)
        case "claude":
            assert settings.anthropic_api_key is not None  # noqa: S101 - Settings checks it
            claude = anthropic.AsyncAnthropic(
                api_key=settings.anthropic_api_key.get_secret_value(),
                timeout=timeout,
                max_retries=2,  # the SDK retries rate limits and overload, with backoff
            )
            return Claude(claude, settings.claude_model)
        case "fake":
            return Fake()
