---
name: split-epic
description: Split an epic into ordered, independently deliverable stories and write them to stories.json. Only for epics.
---

# Split an epic into stories

Use this only when the task says the workflow is an **epic**. Each story you write becomes its own workflow: a developer plans, builds and reviews it, DevOps deploys it to UAT and QA verifies it, and only then does the next story start. So the order is the build order.

## How to split

1. Design the whole epic first (`architecture.md`, ADRs, `branching.md`), then cut it into stories.
2. Make each story a **vertical slice** that can be built, tested and deployed on its own: domain, service, API and tests together. Never write a "tests only" or "refactor only" story.
3. Order the stories so each builds on the ones before it. Story 1 must work alone.
4. Aim for 2 to 6 stories. If one would take more than a day of work, split it.
5. Every story gets 2 to 5 testable acceptance criteria.
6. Reuse the epic's design: refer to sections of `architecture.md` instead of repeating them.

## stories.json

Write `aidlc-docs/{key}/architecture/stories.json`:

```json
{
  "stories": [
    {
      "title": "Add the CANCELLED order status and the cancel rule",
      "description": "Short paragraph: what changes and why, with a pointer to the architecture.md section.",
      "acceptanceCriteria": [
        "OrderStatus has CANCELLED",
        "OrderService.cancel moves NEW and PAID orders to CANCELLED",
        "Cancelling a SHIPPED order throws IllegalStateException"
      ],
      "repos": ["demo-orders-service"]
    }
  ]
}
```

- `title` is required; the factory names the stories `{key}-S1`, `{key}-S2`, … in this order.
- Leave `branch` out: the factory names each story's branch `feature/{key}-S<n>-<title>` and bases it on the previous story's branch.
- Also list the stories, one line each, in a "Stories" section at the end of `architecture.md` so people can read the split.
