---
id: git-branching
title: Branching strategy
applies: on-request
---

- One feature branch per story per repository: `feature/{key}-<short-kebab-name>`, e.g. `feature/DEMO-101-cancel-order`.
- Branch from the repository's default branch (`main` unless the repo catalog says otherwise).
- Commit messages: `{key}: <imperative summary>`. One commit per plan task.
- Push only the feature branch. Never push to `main`, `master`, `develop` or a release branch.
- The merge request targets the base branch and needs the review agent's APPROVE plus a human approval at the gate.
- If several repositories change, use the same branch name in each so they can be found together.
- **Stories of an epic** are stacked. Story 1 branches from the default branch; story N branches from story N-1's branch (the task names it as the base). Diff and log against that base, not `main`. Merge them in order.
