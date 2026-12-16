---
id: glossary
title: Glossary
personas: [product-owner, team-lead, architect, developer, devops, qa]
---

# Glossary

- **AIDLC** – AI-driven development lifecycle: a story moves through phases, each run by an agent and closed by a human gate.
- **Workflow Manager** – the web app where personas trigger agents and approve gates.
- **Factory CLI** – the runner that creates a fresh workspace, compiles this pack for a harness, runs the agent and streams events back.
- **Harness** – the agent tool that talks to the model: OpenCode, Cursor agent CLI, Claude Code.
- **Pack** – this folder: rules, skills, agents, knowledge. Vendor neutral.
- **Artifact** – a file an agent writes under `aidlc-docs/{key}/<phase>/`; artifacts are the state between phases.
- **Gate** – the approval step after each agent run. No steering happens during a run.
- **BYOM** – bring your own model: any OpenAI-compatible endpoint configured in Settings.
