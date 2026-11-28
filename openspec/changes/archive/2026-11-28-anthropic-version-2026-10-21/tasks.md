## 1. Evidence

- [x] 1.1 The guide's searches over `src/` and `scripts/`: no `temperature`, `top_p`, `top_k`, `document` block, `citations`, `search_result` or Admin API use; only the version constant, two test assertions and one script constant name `2023-06-01`.
- [x] 1.2 Live docs: the versions page lists `2026-10-21` as the latest and recommends it; no end date for `2023-06-01`.
- [x] 1.3 `scripts/capture-claude-key-free.py`: both invalid-key 401s re-captured under `2026-10-21`, the same shape and message as before. The API checks the key before the version, so they don't prove the version is accepted; only a real key can.

- [x] 1.4 The key in the environment returned `invalid x-api-key` under both versions and both auth headers (free `GET /v1/models` calls); nothing was written. `scripts/capture-claude-live.py` is kept for a valid key.

## 2. Change

- [x] 2.1 `DirectApiService.ANTHROPIC_VERSION` = `2026-10-21`; `DirectApiServiceTest`'s two header assertions; `scripts/capture-model-not-found.py`.

- [x] 2.2 After review:
  - `DirectApiServiceTest` asserts the Claude body's exact keys (`model`, `max_tokens`, `messages`; one user message of plain text), so a sampling parameter, which 2026-10-21 rejects, fails it (mutation: adding `temperature` fails the test);
  - `DirectApiErrorsContractTest` checks the live 401 captures carry one request ID in the header and the body;
  - the key-free script refuses a missing or mismatched request ID;
  - the live script asks for the models list as the plugin does (`limit=1000`) and refuses a partial page.

## 3. Docs and verification

- [x] 3.1 `fixtures/ai/README.md` (which version each capture was made under), CHANGELOG.
- [x] 3.2 `./gradlew build`, `openspec validate --all --strict`.
