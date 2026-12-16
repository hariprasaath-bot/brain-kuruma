---
name: write-architecture
description: Write the target design for one story as architecture.md, ready for a planner to turn into tasks.
---

# Write architecture

`aidlc-docs/{key}/architecture/architecture.md` sections:

1. **Context** – the problem in 3 lines and the SME steps it covers.
2. **Components** – a small diagram as a fenced `text` block (boxes and arrows) plus a table: component · repository · new/changed · responsibility.
3. **API contract** – for every new or changed endpoint: method, path, request JSON, response JSON, status codes, who may call it.
4. **Data** – entity or table changes, migrations, enum values.
5. **UI** – Angular components and services that change; user-visible behaviour.
6. **Error handling and security** – exceptions → status codes, authorisation.
7. **Test strategy** – which layer proves what; the coverage target.
8. **Risks and alternatives** – what you rejected and why (link ADRs).

Write the branching strategy to `branching.md` (see the `git-branching` rule): a table repository · base branch · feature branch · merge target.
