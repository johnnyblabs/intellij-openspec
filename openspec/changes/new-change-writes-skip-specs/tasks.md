## 1. Rule

- [x] 1.1 Capture `new change` with schemas that do and don't generate specs on 1.3.0, 1.9.0, 1.10.0, 2.0.0 and 2.4.1 (`scripts/capture-new-change-skip-specs.py`)
- [x] 1.2 Add the release boundary and a reader that finds the change's schema (project, user, built-in) and tells whether any artifact generates specs
- [x] 1.3 Write `skip_specs: true` from New Change with no CLI, reading the schema off the UI thread with the existing refresh

## 2. Tests and docs

- [x] 2.1 A contract test replaying every case on every captured release, and the boundary from the captures
- [x] 2.2 A platform test: New Change with no CLI writes the marker for a project schema with no specs artifact, and not before 1.10.0
- [x] 2.3 Update `docs/cli-parity.md`, `fixtures/cli/README.md` and the CHANGELOG
