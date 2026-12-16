---
id: core
title: Core rules for every agent
applies: always
---

- You run **unattended**. Nobody will answer a question during the run. If something is unclear, make the safest reasonable assumption, write it under "Assumptions" in your artifact, and add open questions to `aidlc-docs/{key}/<phase>/questions.md`. People answer them at the gate.
- Stay inside your phase. Write only where your agent definition allows (normally `aidlc-docs/{key}/<phase>/`).
- Everything you produce is an artifact the next phase reads. Write for a busy engineer: short sections, concrete file and class names, no filler.
- Prefer evidence over guesses. When you claim something about the code, name the file.
- Never invent results. If a command failed, say it failed and include the last lines of output.
- Never print, log or commit secrets, tokens or passwords.
- Finish by writing `state-update.json` in your phase folder, even when the run partly failed (`"summary"` says what failed).
