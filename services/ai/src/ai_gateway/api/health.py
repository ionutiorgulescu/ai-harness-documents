"""Liveness: the process is up and serving HTTP.

It never calls a model provider: a provider being down is not a reason to restart the gateway.
A separate readiness check that asks the provider comes with the providers (phase 6).
"""

from fastapi import APIRouter

import ai_gateway
from ai_gateway.api.schemas import HealthResponse

router = APIRouter(tags=["health"])


@router.get("/health")
async def health() -> HealthResponse:
    return HealthResponse(status="ok", version=ai_gateway.__version__)
