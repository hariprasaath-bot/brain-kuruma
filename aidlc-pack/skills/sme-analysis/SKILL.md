---
name: sme-analysis
description: Produce SME level steps for a story from the requirement and the cloned code.
---

# SME analysis

Write `aidlc-docs/{key}/sme/sme-analysis.md` with exactly these sections:

1. **Summary** – what the story asks, in 3 lines, in business words.
2. **Current behaviour** – how the system works today for this area, with file references (`repos/<name>/src/.../OrderService.java`).
3. **Impacted areas** – table: repository · layer (API, service, data, UI, config) · file/class · change needed.
4. **SME level steps** – numbered steps a developer would follow, in business order (e.g. 1. add CANCELLED status, 2. allow cancel only when status is NEW or PAID, 3. expose `POST /orders/{id}/cancel`, 4. show a Cancel button…). Each step names its acceptance check.
5. **Edge cases and rules** – validation, state transitions, permissions, concurrency.
6. **Test ideas** – unit, API and UI checks that prove the steps.
7. **UI impact** – which screens change and how (or "None: back-end only"). This drives `uiChange` in `state-update.json`.
8. **Assumptions** and **Open questions**.

Keep it under ~150 lines. Prefer tables and lists to prose.
