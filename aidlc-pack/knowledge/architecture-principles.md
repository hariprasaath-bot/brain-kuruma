---
id: architecture-principles
title: Architecture principles
personas: [architect, developer, team-lead]
---

# Architecture principles

1. **Small, reversible changes.** Prefer extending an existing service over adding a new one.
2. **API first.** Agree the REST contract (architecture.md) before code. Backward compatible changes only, unless an ADR says otherwise.
3. **State machines are explicit.** Entity status changes go through one service method that checks the allowed transitions and returns 409 on an invalid one.
4. **The backend owns the rules.** The Angular app reflects them (disable/hide actions) but never replaces them.
5. **Observability by default.** Actuator health on every service; meaningful log lines for state changes.
6. **Tests prove behaviour.** Each acceptance criterion maps to at least one automated test.
