---
name: write-adr
description: Record one architecture decision as a short ADR.
---

# Write an ADR

File: `aidlc-docs/{key}/architecture/adr/NNN-kebab-title.md` (NNN = 001, 002…).

```markdown
# NNN. <Decision title>
Status: Proposed
Context: <the forces, 2–4 lines>
Decision: <what we do>
Alternatives: <option – why not>, <option – why not>
Consequences: <what gets easier, what gets harder>
```

One decision per ADR. Write one only for real choices (a new endpoint style, a state machine, a new dependency), not for every class.
