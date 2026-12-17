import logging

import pytest
from pydantic import ValidationError

from ai_gateway.config import ConfigError, load_settings


def test_defaults_match_the_local_setup() -> None:
    settings = load_settings()

    assert settings.log_level == "info"
    assert settings.ai_gateway_host == "127.0.0.1"
    assert settings.ai_gateway_port == 8101  # not ai-harness-lab's 8100: both can run


def test_reads_and_converts_environment_variables(clean_env: pytest.MonkeyPatch) -> None:
    clean_env.setenv("AI_GATEWAY_PORT", "9000")
    clean_env.setenv("LOG_LEVEL", "debug")

    settings = load_settings()

    assert settings.ai_gateway_port == 9000  # the string "9000" becomes an int
    assert settings.log_level == "debug"


def test_ignores_other_services_variables(clean_env: pytest.MonkeyPatch) -> None:
    clean_env.setenv("POSTGRES_PASSWORD", "not-ours")

    load_settings()  # no error for a variable we don't declare


def test_reports_every_problem_at_once_by_variable_name(clean_env: pytest.MonkeyPatch) -> None:
    clean_env.setenv("AI_GATEWAY_PORT", "0")
    clean_env.setenv("LOG_LEVEL", "verbose")

    with pytest.raises(ConfigError) as caught:
        load_settings()

    named = [problem.split(":")[0] for problem in caught.value.problems]
    assert named == ["LOG_LEVEL", "AI_GATEWAY_PORT"]


def test_error_never_contains_the_value(clean_env: pytest.MonkeyPatch) -> None:
    marker = "value-that-must-not-leak"
    clean_env.setenv("AI_GATEWAY_PORT", marker)

    with pytest.raises(ConfigError) as caught:
        load_settings()

    assert "AI_GATEWAY_PORT" in str(caught.value)
    assert marker not in str(caught.value)
    assert caught.value.__cause__ is None  # the raw pydantic error is not chained


def test_settings_are_immutable() -> None:
    settings = load_settings()

    with pytest.raises(ValidationError):
        settings.ai_gateway_port = 1  # type: ignore[misc]


@pytest.mark.parametrize(
    ("log_format", "expected"), [("auto", None), ("json", True), ("console", False)]
)
def test_log_format_chooses_json_or_leaves_it_automatic(
    clean_env: pytest.MonkeyPatch, log_format: str, expected: bool | None
) -> None:
    clean_env.setenv("LOG_FORMAT", log_format)

    assert load_settings().log_as_json is expected


@pytest.mark.parametrize(
    ("level", "expected"),
    [("fatal", logging.CRITICAL), ("warn", logging.WARNING), ("trace", logging.DEBUG)],
)
def test_maps_shared_log_levels_to_python(
    clean_env: pytest.MonkeyPatch, level: str, expected: int
) -> None:
    clean_env.setenv("LOG_LEVEL", level)

    assert load_settings().python_log_level == expected


def test_claude_needs_a_key_and_never_shows_it(clean_env: pytest.MonkeyPatch) -> None:
    clean_env.setenv("AI_PROVIDER", "claude")
    with pytest.raises(ConfigError, match="ANTHROPIC_API_KEY is required"):
        load_settings()

    clean_env.setenv("ANTHROPIC_API_KEY", "sk-ant-test-secret-value")
    settings = load_settings()
    assert settings.model == "claude-sonnet-5-5"
    assert "sk-ant-test-secret-value" not in repr(settings)
