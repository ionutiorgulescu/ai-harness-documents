"""Runtime configuration, validated once at start-up.

Same rules as every service in this repository:

- The environment is the only source of configuration (12-factor). Loading the `.env`
  file is the launcher's job (`uv run --env-file ../../.env ...`), so this module reads
  `os.environ` and nothing else.
- Validation fails fast and reports every problem at once, by variable name.
- Error messages never contain the offending values, so a secret can't leak into logs.
- The result is immutable.

The provider that reads documents is chosen here (ADR 0035): Ollama by default, the Claude API
with a key, or a fake for tests.
"""

import logging
from typing import Annotated, Literal

from pydantic import AnyHttpUrl, Field, SecretStr, ValidationError, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

Port = Annotated[int, Field(ge=1, le=65_535)]

# The log levels used across the whole repository, mapped to Python's.
LogLevel = Literal["fatal", "error", "warn", "info", "debug", "trace"]
_PYTHON_LOG_LEVELS: dict[LogLevel, int] = {
    "fatal": logging.CRITICAL,
    "error": logging.ERROR,
    "warn": logging.WARNING,
    "info": logging.INFO,
    "debug": logging.DEBUG,
    "trace": logging.DEBUG,  # Python has no finer level than DEBUG
}

# auto: readable in a terminal, JSON otherwise. Containers set it explicitly, because
# `docker run -t` makes a terminal and would silently switch logs to plain text.
LogFormat = Literal["auto", "json", "console"]


class Settings(BaseSettings):
    """Each field is read from the environment variable of the same name, in capitals."""

    model_config = SettingsConfigDict(
        frozen=True,  # immutable after start-up
        extra="ignore",  # the shared .env also holds other services' variables
    )

    log_level: LogLevel = "info"
    log_format: LogFormat = "auto"

    ai_gateway_host: str = Field(default="127.0.0.1", min_length=1)
    ai_gateway_port: Port = 8101

    ai_provider: Literal["ollama", "claude", "fake"] = "ollama"
    ollama_url: AnyHttpUrl = AnyHttpUrl("http://127.0.0.1:11434")
    ollama_model: str = Field(default="qwen3.5:9b", min_length=1)
    ai_read_timeout_seconds: int = Field(default=120, ge=1, le=600)
    # SecretStr: printing the settings shows ********** instead of the key.
    anthropic_api_key: SecretStr | None = None
    claude_model: str = Field(default="claude-sonnet-5-5", min_length=1)

    @model_validator(mode="after")
    def _claude_needs_a_key(self) -> Settings:
        if self.ai_provider == "claude" and not self.anthropic_api_key:
            raise ValueError("ANTHROPIC_API_KEY is required when AI_PROVIDER is claude")
        return self

    @property
    def model(self) -> str:
        """The model the chosen provider reads with."""
        return {"ollama": self.ollama_model, "claude": self.claude_model, "fake": "fake"}[
            self.ai_provider
        ]

    @property
    def python_log_level(self) -> int:
        return _PYTHON_LOG_LEVELS[self.log_level]

    @property
    def log_as_json(self) -> bool | None:
        """True or False when set explicitly; None lets the logger decide ("auto")."""
        return {"auto": None, "json": True, "console": False}[self.log_format]


class ConfigError(Exception):
    """Invalid configuration. The message names variables, never their values."""

    def __init__(self, problems: list[str]) -> None:
        self.problems = problems
        lines = "\n".join(f"  - {problem}" for problem in problems)
        super().__init__(f"Invalid configuration:\n{lines}")


def load_settings() -> Settings:
    """Read and validate the environment. Raises ConfigError listing every problem."""
    try:
        return Settings()
    except ValidationError as error:
        # include_input=False drops the offending values from the details.
        problems = [
            f"{'.'.join(str(part) for part in detail['loc']).upper()}: {detail['msg']}"
            for detail in error.errors(include_input=False, include_url=False)
        ]
        raise ConfigError(problems) from None  # `from None`: don't chain the raw error
