---
id: artifacts-and-state
title: Artifacts and state hand-off
applies: always
---

The workspace is created fresh for every run and deleted afterwards. Only what you write under `aidlc-docs/{key}/` survives.

```
aidlc-docs/{key}/
  requirement.md          # from Jira, read only
  state.json              # merged state so far, read only
  sme/ architecture/ dev-plan/ dev-build/ dev-review/ uat-deploy/ qa-verify/
```

- Read earlier phases' folders; never edit them.
- Write your outputs into your own phase folder with the exact file names your agent definition lists.
- `state-update.json` in your phase folder is merged into `state.json` by the Factory CLI. Use only these keys: `repos`, `branch`, `baseBranch`, `commits`, `verdict`, `coverage`, `summary`.
- Markdown artifacts start with a level-1 title and a 2–4 line summary.
