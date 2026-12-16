---
name: code-review
description: Review a feature branch against the requirement, plan and rules, and give a clear verdict.
---

# Code review

Check, in this order:
1. **Requirement** – does the diff do what the story and SME steps ask? Anything missing?
2. **Plan coverage** – every task in `plan.md` done? Anything done that is not in the plan?
3. **Correctness** – state transitions, null handling, validation, transactions, error codes.
4. **Rules** – `java-spring`, `angular`, `security`, `git-branching` (branch name, commit messages).
5. **Tests** – does a test fail if the feature is broken? Edge cases covered?
6. **Build** – `mvn -q verify` result.

`review.md`:
```markdown
# Review: {key}
Verdict: APPROVE | CHANGES REQUESTED
| # | Severity | File:line | Finding | Suggestion |
```
Severity: blocker, major, minor, nit. Any blocker means CHANGES REQUESTED.
