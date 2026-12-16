---
name: implement-in-branch
description: Implement plan.md task by task on the feature branch, with tests, one commit per task, then push.
---

# Implement in a branch

```bash
cd repos/<name>
git checkout -b feature/{key}-<name>     # exactly the branch from plan.md, from the base branch the task names
# for each task:
#   edit code + tests
mvn -q -Dtest=<TestClass> test           # the task's own test first
git add -A && git commit -m "{key}: <task title>"
# after the last task:
mvn -q verify                            # full build and coverage
git push -u origin feature/{key}-<name>
```

- If a test fails, fix it before the next task. If you cannot fix it in 3 attempts, stop, commit what works, and say so in `build-report.md`.
- Keep changes minimal and in the style of the surrounding code.
- `build-report.md` lists: tasks done/not done, files changed (`git diff --stat <base>...HEAD`), test summary, commit list (`git log --oneline <base>..HEAD`), where `<base>` is the base branch from the task (usually `main`; the previous story's branch for a story of an epic), push result.
