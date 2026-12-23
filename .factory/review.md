# Review standards

The software factory's automated review reads this file alongside `AGENTS.md`,
`GLOSSARY.md` and `docs/adr/`. A PR fails review only for breaching a rule
written in one of them, or the ticket it closes.

Add a rule each time a human reviewer catches something the automated review missed.

## Checks

- `./gradlew test` must pass.
- `./gradlew integrationTest` must pass when the PR touches persistence, Liquibase
  changesets, Keycloak or OIDC. It needs Docker and takes several minutes.
- `scripts/*.test.sh` must pass when the PR touches `scripts/` or `charts/`.

## Rules

- Domain terms follow `GLOSSARY.md`. A new term is added there in the same PR.
- A PR does not contradict an accepted ADR in `docs/adr/`. Changing a decision
  means a new ADR in the same PR.
