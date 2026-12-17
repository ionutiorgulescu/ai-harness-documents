"""Reading fields from a document (ADR 0034), without the web framework.

`pages` turns a file into page images, `fields` describes what to read and checks what was
read, `answers` writes the prompt and takes the JSON out of a model's answer, `providers` asks a
model, and `service` puts them together. The HTTP layer (`ai_gateway.api`) calls `service`.
"""
