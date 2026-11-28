# Proposal

## Why

The plugin's Claude requests send `anthropic-version: 2023-06-01`. Anthropic released API version `2026-10-21`, and the versions page recommends the latest version whenever possible. `2023-06-01` has no announced end date. Tracked in the linked tracker entry.

The new version's changes ([versions page](https://platform.claude.com/docs/en/api/versioning), [migration guide](https://platform.claude.com/docs/en/api/migration-2026-10-21)) don't touch what the plugin sends or reads:
- **Messages API:** `temperature`, `top_p` and `top_k` are removed; a `document` block directly in an `assistant` message, and a `text` block with `citations` in a `user` message, return a 400. The plugin sends `model`, `max_tokens` and one user text message, and none of these.
- **Admin API and Claude Enterprise Analytics API:** deprecated response fields are removed. The plugin calls neither.
- **Models API:** the version history and the guide list no change to it.
- **SDK and CLI changes:** none apply. The plugin sends raw HTTP, already with `Authorization: Bearer`.

## What Changes

- **The version.** `DirectApiService.ANTHROPIC_VERSION` becomes `2026-10-21`, so every Claude request (generation, the connection test, the model list) sends it.
- **Captures.** The two key-free captures (an invalid key's 401 from `GET /v1/models` and `POST /v1/messages`) are re-captured under `2026-10-21` by a new `scripts/capture-claude-key-free.py`. Both have the same shape and message as under `2023-06-01`. The captures that need a key stay from `2023-06-01`, recorded as such: the version history and the migration guide list no Messages or Models response change, and `2026-10-21`'s Messages changes are all on the request side. That is read from the docs, not checked live.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `ai-integration`: Claude requests send `anthropic-version: 2026-10-21`.

## Impact

- **Code:** `DirectApiService` (the version constant).
- **Fixtures:** `fixtures/ai/claude/errors/{models,messages}-401-invalid-key.*` re-captured; `fixtures/ai/README.md` records which captures were made under which version.
- **Scripts:** `scripts/capture-claude-key-free.py` (new); `scripts/capture-model-not-found.py` sends the new version.
- **Not verified live:** the only key available was rejected (`invalid x-api-key` under both versions), so no authenticated request has been sent with the new version. The first user request with a valid key is the live check. `scripts/capture-claude-live.py` re-captures the key-backed fixtures once a valid key is available.
- **UI:** none.
- **Platform:** none; IntelliJ 2024.2+ support is unaffected.
