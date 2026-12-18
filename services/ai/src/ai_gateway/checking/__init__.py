"""Answering yes-or-no questions about a document (ADR 0040), without the web framework.

It reuses reading's pages and providers: `questions` describes what is asked, writes the prompt
and checks every answer, and `service` puts them together. The HTTP layer calls `service`.
"""
