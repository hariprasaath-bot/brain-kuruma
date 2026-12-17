---
name: incident-triage
description: How to go from an alert to a root cause and a fix story, with evidence
---
# Incident triage

Use this when a monitoring rule fires for an application.

## 1. Signal

- Rule, metric, current value and threshold, and when it started.
- Related metrics that moved with it (latency with CPU, 5xx with a deployment, memory with GC).

## 2. Impact

- Requests and users affected, endpoints, status codes, error rate.
- Is it getting worse, steady or recovering?

## 3. Evidence

- Logs: group by exception type and message; count each group; quote one stack trace.
- Changes: deployments, config and data loads in the last 24 hours.
- Code: the class and method the stack trace or hot endpoint leads to, from the repo in
  `knowledge/repos.yaml`.

## 4. Root cause

One or two sentences a developer can act on, with a confidence level:
- **High**: the evidence points one way and explains every symptom.
- **Medium**: it explains most symptoms; say what would confirm it.
- **Low**: a lead to check, not a conclusion.

## 5. Mitigation and fix

- **Mitigation**: what operations can do now (restart, scale, feature flag, quarantine data).
  Recommend it; never do it.
- **Fix**: the code or config change that stops it happening again, plus the test and the alert
  that would catch it next time.

## 6. Story

Draft the Jira story the factory will build:

- **Title**: what to fix, from the user's point of view ("Fix 500 errors when ...").
- **Background**: incident id, app, environment, signal and when it started.
- **What we saw**: the evidence, short.
- **Root cause** and confidence.
- **Acceptance criteria**: testable, including "the alert stays quiet under the same load".
- **Plan**: the steps, ending with watching the metric after release.

## triage.md

Sections: Summary, Signal, Impact, Evidence, Root cause, Mitigation, Fix, Plan, Proposed story.
