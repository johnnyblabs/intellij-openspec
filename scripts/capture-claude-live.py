#!/usr/bin/env python3
"""Re-capture the Claude fixtures that need a real API key, under the plugin's anthropic-version.

The key and workspace come from the environment only, never a file or an argument:

    CLAUDE_API_KEY_FOR_OPENSPEC         an Anthropic API key (not scoped to a workspace, as the captures need)
    CLAUDE_API_WORKSPACE_FOR_OPENSPEC   the workspace ID sent as anthropic-workspace-id

By default only the free calls run (an error or a model list is not billed):

    models-list-live.json               GET  /v1/models with the workspace header
    models-400-unscoped-key.json        GET  /v1/models without it
    models-400-invalid-workspace-id.json GET /v1/models with a well-formed but unknown workspace ID
    messages-400-missing-max-tokens.json POST /v1/messages without max_tokens

With --paid it also sends the three Messages requests the response parser is tested on (billed, a few cents):

    messages-text-only.json             claude-sonnet-5, a short reply
    messages-thinking-first.json        claude-sonnet-5-5 (thinking on by default: a thinking block before the text)
    messages-specs-multi-file.json      claude-sonnet-5-5 with the saved real specs prompt (messages-specs-multi-file.prompt.md)

Sanitized as the README says: message and request ids, thinking signatures. The run fails if the key or the
workspace ID appears in anything it would write. Usage: scripts/capture-claude-live.py [--paid]
"""
import json
import os
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
OUT = REPO / "src/test/resources/fixtures/ai/claude"
ANTHROPIC_VERSION = "2026-10-21"  # DirectApiService.ANTHROPIC_VERSION
KEY = os.environ.get("CLAUDE_API_KEY_FOR_OPENSPEC", "")
WORKSPACE = os.environ.get("CLAUDE_API_WORKSPACE_FOR_OPENSPEC", "")
UNKNOWN_WORKSPACE = "wrkspc_00000000000000000000000000"


def call(method, path, body=None, workspace=None):
    headers = {"Authorization": f"Bearer {KEY}", "anthropic-version": ANTHROPIC_VERSION,
               "User-Agent": "openspec-fixture-capture"}
    if workspace:
        headers["anthropic-workspace-id"] = workspace
    data = None
    if body is not None:
        headers["content-type"] = "application/json"
        data = json.dumps(body).encode()
    request = urllib.request.Request("https://api.anthropic.com" + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=300) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode())


def sanitize(obj):
    if isinstance(obj, dict):
        out = {}
        for k, v in obj.items():
            if k == "request_id":
                out[k] = "req_SANITIZED"
            elif k == "id" and isinstance(v, str) and v.startswith("msg_"):
                out[k] = "msg_SANITIZED"
            elif k == "signature":
                out[k] = "SIGNATURE_SANITIZED"
            else:
                out[k] = sanitize(v)
        return out
    if isinstance(obj, list):
        return [sanitize(v) for v in obj]
    return obj


def write(name, status, expected, obj):
    if status != expected:
        raise SystemExit(f"{name}: expected HTTP {expected}, got {status}: {json.dumps(obj)[:300]}")
    text = json.dumps(sanitize(obj), indent=2, ensure_ascii=False) + "\n"
    if (KEY and KEY in text) or (WORKSPACE and WORKSPACE in text) or re.search(r"sk-ant|wrkspc_[A-Za-z0-9]{6}", text):
        raise SystemExit(f"{name}: a key or workspace ID would be written; not writing")
    (OUT / name).write_text(text)
    print(f"  {name}: HTTP {status}")


def main():
    if not KEY or not WORKSPACE:
        sys.exit("set CLAUDE_API_KEY_FOR_OPENSPEC and CLAUDE_API_WORKSPACE_FOR_OPENSPEC")
    # As the plugin asks for it (one page of up to 1000); a partial page is refused rather than saved.
    status, models = call("GET", "/v1/models?limit=1000", workspace=WORKSPACE)
    if status == 200 and models.get("has_more"):
        raise SystemExit("models-list-live.json: has_more is true, a partial page; not writing")
    write("models-list-live.json", status, 200, models)
    write("models-400-unscoped-key.json", *reorder(call("GET", "/v1/models"), 400))
    write("models-400-invalid-workspace-id.json", *reorder(call("GET", "/v1/models", workspace=UNKNOWN_WORKSPACE), 400))
    write("messages-400-missing-max-tokens.json", *reorder(call("POST", "/v1/messages", workspace=WORKSPACE, body={
        "model": "claude-sonnet-5", "messages": [{"role": "user", "content": "Hi"}]}), 400))
    if "--paid" not in sys.argv:
        return
    write("messages-text-only.json", *reorder(call("POST", "/v1/messages", workspace=WORKSPACE, body={
        "model": "claude-sonnet-5", "max_tokens": 256,
        "messages": [{"role": "user", "content": "In two sentences, what is spec-driven development?"}]}), 200))
    write("messages-thinking-first.json", *reorder(call("POST", "/v1/messages", workspace=WORKSPACE, body={
        "model": "claude-sonnet-5-5", "max_tokens": 1024,
        "messages": [{"role": "user", "content": "In two sentences, what is spec-driven development?"}]}), 200))
    prompt = (OUT / "messages-specs-multi-file.prompt.md").read_text()
    write("messages-specs-multi-file.json", *reorder(call("POST", "/v1/messages", workspace=WORKSPACE, body={
        "model": "claude-sonnet-5-5", "max_tokens": 4096, "messages": [{"role": "user", "content": prompt}]}), 200))


def reorder(result, expected):
    status, obj = result
    return status, expected, obj


if __name__ == "__main__":
    main()
