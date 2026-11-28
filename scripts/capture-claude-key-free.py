#!/usr/bin/env python3
"""Re-capture the Claude fixtures that need no API key, under the plugin's anthropic-version.

An invalid key gets a 401 from both endpoints the plugin calls, free, so these captures can be refreshed by anyone.
Writes, under src/test/resources/fixtures/ai/claude/errors/:

    models-401-invalid-key.{json,headers}     GET  /v1/models
    messages-401-invalid-key.{json,headers}   POST /v1/messages (model, max_tokens, one user text message)

with the fake key `sk-fixture-invalid-key` (nothing to sanitize; the request ids are the real ones returned). The
API checks the key before the version, so a 401 doesn't prove the version is accepted: only a real key can. The paid
captures (messages text-only, thinking-first, multi-file; the models list; the 400s) need a key; see the README.

Usage: scripts/capture-claude-key-free.py
"""
import json
import urllib.error
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
OUT = REPO / "src/test/resources/fixtures/ai/claude/errors"
ANTHROPIC_VERSION = "2026-10-21"  # DirectApiService.ANTHROPIC_VERSION
KEY = "sk-fixture-invalid-key"


def capture(name, url, body=None):
    headers = {"Authorization": f"Bearer {KEY}", "anthropic-version": ANTHROPIC_VERSION,
               "User-Agent": "openspec-fixture-capture"}
    data = None
    if body is not None:
        headers["content-type"] = "application/json"
        data = json.dumps(body).encode()
    request = urllib.request.Request(url, data=data, headers=headers, method="POST" if body is not None else "GET")
    try:
        urllib.request.urlopen(request, timeout=30)
        raise SystemExit(f"{name}: expected a 401")
    except urllib.error.HTTPError as e:
        if e.code != 401:
            raise SystemExit(f"{name}: expected a 401, got {e.code}")
        text = e.read().decode()
        header_id = e.headers.get("request-id")
        body_id = json.loads(text).get("request_id")
        if not header_id or header_id != body_id:
            raise SystemExit(f"{name}: request-id header {header_id!r} doesn't match the body's {body_id!r}; not writing")
        (OUT / f"{name}.json").write_text(text)
        kept = [f"content-type: {e.headers.get('content-type')}", f"request-id: {header_id}"]
        (OUT / f"{name}.headers").write_text("\n".join(kept) + "\n")
        print(f"  {name}: {text}")


capture("models-401-invalid-key", "https://api.anthropic.com/v1/models")
capture("messages-401-invalid-key", "https://api.anthropic.com/v1/messages",
        {"model": "claude-opus-5-5", "max_tokens": 16, "messages": [{"role": "user", "content": "Hi"}]})
