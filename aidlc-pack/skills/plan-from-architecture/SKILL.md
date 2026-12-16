---
name: plan-from-architecture
description: Turn architecture.md and branching.md into a numbered implementation plan with tests and done checks.
---

# Plan from architecture

`aidlc-docs/{key}/dev-plan/plan.md`:

```markdown
# Plan: {key} <title>
Branch: feature/{key}-<name> (from the base branch in the task, per branching.md)
Repositories: <list>

## Task 1 – <title>
Files: src/main/java/.../OrderStatus.java, src/test/java/.../OrderStatusTest.java
Change: <what>
Test: <the test that proves it>
Done when: <command and expected result, e.g. `mvn -q -Dtest=OrderStatusTest test` passes>
```

Rules:
- Order tasks so the build stays green after each one: model → service → controller → UI.
- Every task has a test. Put the API contract test before the UI task.
- Last task: run the full build (`mvn -q verify`) and update docs if an endpoint changed.
- Mention the branching strategy explicitly at the top; the build agent creates exactly that branch.
