"""Model gateway for the document checks.

A stateless HTTP service between the Java service and the language models (ADR 0002). In later
phases it reads documents and asks a model to extract fields or judge a rule, through Ollama or
the Claude API (ADR 0003). It never decides an application or stores anything: that is the Java
service's job.
"""

from importlib.metadata import version

# Read from the installed package metadata, so pyproject.toml stays the only place
# the version is written.
__version__ = version("ai-gateway")
