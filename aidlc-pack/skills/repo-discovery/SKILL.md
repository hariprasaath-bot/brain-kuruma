---
name: repo-discovery
description: Choose which repositories from the knowledge-base catalog a story touches, clone only those, and record the choice in repos.json.
---

# Repo discovery

1. Open `knowledge/repos.yaml`. Each entry has `name`, `url`, `stack`, `owns` (domains and features) and `defaultBranch`.
2. Match the requirement's nouns and verbs against `owns`. A story about "order cancellation" matches a repo that owns `orders`. A UI change also needs the Angular repo that owns that screen.
3. Clone each match: `git clone <url> repos/<name>`. Authentication is already configured in the environment; never put tokens in URLs.
4. Confirm the clone by listing the top level and reading the build file (`pom.xml` / `package.json`).
5. Write `aidlc-docs/{key}/sme/repos.json`:

```json
{ "repos": [
  { "name": "<repo name from repos.yaml>", "url": "<url>", "defaultBranch": "main",
    "reason": "<why: which owns keywords, screens or API paths match the story>" }
] }
```

If nothing matches, clone nothing, explain why in `sme-analysis.md` and add a question to `questions.md`.
