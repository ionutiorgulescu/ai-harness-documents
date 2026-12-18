"""The gateway against its contract (contracts/ai-gateway.openapi.yaml).

Schemathesis generates requests from the contract, sends them to the app in-process, and
checks every response: status codes the contract lists, the declared content types, and
bodies that match the response schemas. Like the Java service's ApiContract check, but it
writes the requests itself.
"""

from pathlib import Path

import schemathesis
from schemathesis.generation.case import Case

from ai_gateway.app import create_app
from ai_gateway.config import Settings

CONTRACT = Path(__file__).parents[4] / "contracts" / "ai-gateway.openapi.yaml"

# Described in the contract (step 7.2) and served from step 7.3; until then left out of both
# checks below. Remove each path from here when the gateway serves it.
NOT_YET_SERVED = {"/check"}

schema = schemathesis.openapi.from_path(CONTRACT)
# The fake provider: contract tests never reach a model.
schema.app = create_app(Settings(ai_provider="fake"))
served_schema = schema.exclude(path=sorted(NOT_YET_SERVED))


@served_schema.parametrize()
# Case is generic over a 4-parameter operation type; spelling it out adds nothing here.
def test_the_gateway_matches_its_contract(case: Case) -> None:  # type: ignore[type-arg]
    case.call_and_validate()


def test_every_route_is_in_the_contract() -> None:
    """The other direction: the gateway serves no path or method the contract doesn't describe.

    FastAPI still builds its own description of the routes (only serving it is turned off), so
    it is compared with the hand-written one.
    """
    served = create_app(Settings(ai_provider="fake")).openapi()["paths"]
    written = {
        path: v for path, v in schema.raw_schema["paths"].items() if path not in NOT_YET_SERVED
    }
    assert {path: sorted(served[path]) for path in served} == {
        path: sorted(written[path]) for path in written
    }
