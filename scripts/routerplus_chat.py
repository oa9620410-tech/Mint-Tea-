#!/usr/bin/env python3
"""RouterPlus CLI check for MintTea.

- Base URL: https://api.routerplus.com/v1 (OpenAI-compatible).
- Reads the API key from the ROUTERPLUS_API_KEY environment variable only.
- Before the first test call, add at least $25 at:
  https://app.routerplus.com/console/billing
- HTTP 429 with error_type=insufficient_quota means low credit: stop and ask
  for credit. Do not retry.
"""
import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE_URL = "https://api.routerplus.com/v1"
ADD_CREDIT_URL = "https://app.routerplus.com/console/billing"
DEFAULT_MODEL = "gpt-4o-mini"
DEFAULT_MAX_TOKENS = 512


class RouterPlusError(RuntimeError):
    def __init__(self, error_type, message, request_id=None, status=0):
        super().__init__(message)
        self.error_type = error_type
        self.request_id = request_id
        self.status = status


def _error_type(payload, header_code):
    try:
        error = json.loads(payload).get("error") or {}
        metadata = error.get("metadata") or {}
        for value in (metadata.get("error_type"), error.get("error_type"), error.get("type")):
            if value:
                return str(value)
    except (ValueError, AttributeError):
        pass
    return header_code or ""


def _error_message(payload):
    try:
        error = json.loads(payload).get("error") or {}
        message = error.get("message")
        return str(message) if message else None
    except (ValueError, AttributeError):
        return None


def chat(prompt, model=DEFAULT_MODEL, max_tokens=DEFAULT_MAX_TOKENS, system=None):
    api_key = os.environ.get("ROUTERPLUS_API_KEY", "")
    if not api_key:
        raise RouterPlusError(
            "missing_api_key",
            "ROUTERPLUS_API_KEY is not set. Export it in the environment. "
            f"Add at least $25 before the first test call: {ADD_CREDIT_URL}",
        )
    if max_tokens <= 0:
        raise ValueError("max_tokens must be positive")
    messages = []
    if system:
        messages.append({"role": "system", "content": system})
    messages.append({"role": "user", "content": prompt})
    body = json.dumps(
        {"model": model, "max_tokens": max_tokens, "messages": messages}
    ).encode("utf-8")

    attempt = 0
    while True:
        request = urllib.request.Request(
            BASE_URL + "/chat/completions",
            data=body,
            method="POST",
            headers={
                "Authorization": "Bearer " + api_key,
                "Content-Type": "application/json",
                "Accept": "application/json",
            },
        )
        try:
            with urllib.request.urlopen(request, timeout=60) as response:
                status = response.status
                headers = response.headers
                payload = response.read().decode("utf-8", errors="replace")
        except urllib.error.HTTPError as exc:
            status = exc.code
            headers = exc.headers
            payload = exc.read().decode("utf-8", errors="replace")

        request_id = headers.get("x-request-id")
        provider = headers.get("x-tm-provider")

        if 200 <= status < 300:
            data = json.loads(payload)
            text = ""
            choices = data.get("choices") or []
            if choices:
                text = (choices[0].get("message") or {}).get("content") or ""
            cost = (data.get("usage") or {}).get("cost")
            print(
                f"request_id={request_id or '-'} cost_usd={cost if cost is not None else '-'} "
                f"provider={provider or '-'}",
                file=sys.stderr,
            )
            return {"text": text, "cost_usd": cost, "request_id": request_id, "provider": provider}

        error_type = _error_type(payload, headers.get("x-tm-error-code"))
        message = _error_message(payload) or f"HTTP {status}"

        if error_type == "insufficient_quota":
            raise RouterPlusError(
                error_type,
                "RouterPlus credit is not enough. Add credit (at least $25) at "
                f"{ADD_CREDIT_URL} and run again manually. {message}",
                request_id,
                status,
            )
        if error_type == "email_not_verified":
            raise RouterPlusError(
                error_type,
                f"Verify your RouterPlus email with the link sent to your inbox. {message}",
                request_id,
                status,
            )
        if error_type == "auth" or status == 401:
            raise RouterPlusError(
                error_type or "auth",
                f"The RouterPlus API key is invalid or disabled. {message}",
                request_id,
                status,
            )

        retryable = (
            error_type == "rate_limit"
            or error_type == "upstream_error"
            or (error_type == "model_unavailable" and status == 502)
            or (not error_type and status >= 500)
        )
        if retryable and attempt == 0:
            attempt += 1
            if error_type == "rate_limit":
                try:
                    wait_seconds = int(headers.get("retry-after") or 1)
                except ValueError:
                    wait_seconds = 1
                wait_seconds = max(0, min(wait_seconds, 60))
            else:
                wait_seconds = 2
            time.sleep(wait_seconds)
            continue

        raise RouterPlusError(error_type or f"http_{status}", message, request_id, status)


def main(argv):
    model = DEFAULT_MODEL
    max_tokens = DEFAULT_MAX_TOKENS
    prompt_parts = []
    index = 0
    while index < len(argv):
        arg = argv[index]
        if arg == "--model" and index + 1 < len(argv):
            model = argv[index + 1]
            index += 2
        elif arg == "--max-tokens" and index + 1 < len(argv):
            max_tokens = int(argv[index + 1])
            index += 2
        else:
            prompt_parts.append(arg)
            index += 1
    prompt = " ".join(prompt_parts).strip() or "Reply with OK"
    try:
        reply = chat(prompt, model=model, max_tokens=max_tokens)
    except RouterPlusError as exc:
        print(f"RouterPlus error [{exc.error_type}]: {exc}", file=sys.stderr)
        return 2
    print(reply["text"])
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
