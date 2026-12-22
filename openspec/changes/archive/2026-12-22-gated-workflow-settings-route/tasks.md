## 1. Profile-disabled actions (#852)

- [x] 1.1 New `disabledDescription` strings naming OpenSpec → Settings…; workflow actions show the description as a toolbar tooltip
- [x] 1.2 Route the notices' Open Settings and the profile widget through `OpenSpecOpenSettingsAction.open`
- [x] 1.3 Tests: both strings, a guard that the named action text equals `OpenSpec.Settings`'s, the action stays disabled, and the openers use the shared opener

## 2. Verify (#853) and the toolbar (#854)

- [x] 2.1 Panel Verify tooltip and the menu Verify's gated description
- [x] 2.2 Tests for both
- [x] 2.3 Record in `docs/feature-reference.md` why Apply and Archive stay off the toolbar

## 3. Docs and gates

- [x] 3.1 CHANGELOG and `docs/feature-reference.md` (tooltip text)
- [x] 3.2 Gates, mutations, full build, `openspec validate --all --strict`
