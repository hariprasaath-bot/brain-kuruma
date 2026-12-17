# Workflow Manager API contract (POC)

Base URL: `http://localhost:8080/api` (the Angular dev server proxies `/api` to it).
All bodies are JSON. Times are ISO-8601 strings. No auth: the UI sends the selected persona id in bodies where it matters.

## Personas, lifecycle, agents

`GET /api/personas`
```json
[{ "id": "architect", "name": "Architect", "description": "Starts the workflow, runs the SME analysis and designs the solution",
   "color": "#0891b2", "agents": ["sme", "architect"], "approves": ["sme", "architecture"] }]
```
Persona ids: `product-owner`, `architect`, `ux-engineer`, `developer`, `devops`, `qa`. (`team-lead` was merged into `architect`; the API still accepts it for older workflows.)

`GET /api/lifecycle` – ordered phases
```json
[{ "id": "ux", "title": "UX design", "group": "Design", "persona": "ux-engineer",
   "approver": "ux-engineer", "agents": ["ux-designer"], "outputs": ["design.md", "mock/index.html"],
   "description": "...", "when": "uiChange", "placeholder": false }]
```
Phase ids in order: `requirement`, `sme`, `ux`, `architecture`, `dev-plan`, `dev-build`, `dev-review`, `uat-deploy`, `qa-verify`, `ready`, `prod-deploy`.
- `requirement` has no agents (it comes from Jira). `ready` is terminal (no agents).
- `when: <fact>` marks a conditional phase. A new workflow doesn't include it. It is inserted when the phase before it is approved, if an agent set that fact to true in its state update (the SME sets `uiChange` and `uiChangeReason`). Otherwise a `skipped` history entry records why.
- `placeholder: true` (`prod-deploy`) is shown but has no agents and never runs.

`GET /api/agents`
```json
[{ "id": "planner", "name": "Planning agent", "description": "...", "persona": "developer",
   "phase": "dev-plan", "skills": ["plan-from-architecture"], "rules": ["core", "git-branching"],
   "outputs": ["plan.md"], "icon": "plan" }]
```

`GET /api/harnesses`
```json
[{ "id": "opencode", "name": "OpenCode", "available": false, "supportsByom": true, "note": "opencode not found on PATH" },
 { "id": "cursor", "name": "Cursor agent CLI", "available": false, "supportsByom": false, "note": "..." },
 { "id": "claude", "name": "Claude Code", "available": true, "supportsByom": false, "note": "..." }]
```

## Workflows

`GET /api/workflows` – list of `Workflow` (same shape as below, `requirement` may be truncated).

`POST /api/workflows` – create from a Jira id
```json
{ "jiraKey": "DEMO-101", "title": "optional, used when Jira is not configured",
  "requirement": "optional markdown, used when Jira is not configured", "persona": "architect",
  "type": "story | epic (default story)" }
```
Returns `Workflow`. 409 if it exists. 400 `{ "error": "..." }` if Jira is not configured and no requirement given.

An **epic** gets only the phases in `lifecycle.yaml → epic.phases` (requirement, sme, architecture), plus a last phase `stories`.
- When its `architecture` run succeeds, the factory checks `architecture/stories.json`. A run without a usable breakdown is marked failed.
- Approving `architecture` creates one story workflow per entry: `<EPIC>-S1`, `<EPIC>-S2`, and so on. A breakdown that is still invalid gets 409 and nothing is created.
- Each story starts at `epic.storyStartsAt` (dev-plan); the phases before it are approved and hold copies of the epic's artifacts.
- Only S1 is open. The others have status `queued` and open in order as the story before them is approved at its last gate.
- Story N's `baseBranch` is story N-1's branch.
- The epic's `stories` phase tracks progress, and the epic completes when every story is ready to deploy.

`GET /api/jira/{key}` – preview `{ "key", "title", "description", "status", "url" }` (404 / 400 with `{error}` when unavailable).

`GET /api/workflows/{key}` – `Workflow`
```json
{
  "key": "DEMO-101", "title": "Add order cancellation", "jiraUrl": "https://.../browse/DEMO-101",
  "requirement": "markdown text from Jira", "status": "in_progress | completed | queued",
  "type": "story | epic",
  "parentKey": "story of an epic: DEMO-20", "parentTitle": "...", "order": 1, "storyCount": 3,
  "stories": ["epic: DEMO-20-S1", "DEMO-20-S2"],
  "storyRefs": [{ "key": "DEMO-20-S1", "title": "...", "order": 1, "status": "in_progress", "currentPhase": "dev-build",
                  "currentPhaseTitle": "Build", "phaseStatus": "running", "branch": "feature/DEMO-20-S1-...", "summary": "...",
                  "assignee": { "name": "Asha Raman", "email": "asha@example.com" } }],
  "assignee": { "name": "Asha Raman", "email": "asha@example.com", "assignedAt": "...", "assignedBy": "auto | <persona>" },
  "currentPhase": "architecture", "createdAt": "...", "updatedAt": "...",
  "repos": [{ "name": "demo-orders-service", "url": "file:///...", "branch": "feature/DEMO-101-cancel-order" }],
  "phases": [{
     "id": "sme", "title": "SME analysis", "group": "Discovery", "persona": "architect", "approver": "architect",
     "agents": ["sme"], "placeholder": false, "status": "locked | ready | running | awaiting_approval | approved | changes_requested | failed",
     "startedAt": null, "completedAt": null, "approvedBy": null, "approvedAt": null,
     "runs": ["run-id-1"], "artifacts": ["sme/sme-analysis.md", "sme/repos.json"],
     "feedback": [{ "by": "architect", "type": "approve | changes", "comment": "...", "at": "..." }]
  }],
  "history": [{ "at": "...", "persona": "architect", "action": "approved", "phase": "sme", "detail": "..." }]
}
```

`POST /api/workflows/{key}/phases/{phaseId}/runs` – trigger an agent
```json
{ "agentId": "sme", "harness": "opencode", "prompt": "free text from the user", "persona": "architect" }
```
Returns `Run` (status `running`). 409 if the phase is not `ready | changes_requested | failed` or a run is active.

`POST /api/workflows/{key}/phases/{phaseId}/approve` body `{ "persona": "architect", "comment": "optional" }` → `Workflow`
`POST /api/workflows/{key}/phases/{phaseId}/approve-without-run` body `{ "persona": "devops", "comment": "optional note" }` → `Workflow`. Only for phases with `manualApproval: true` in lifecycle.yaml (UAT deploy, QA verify, Ready to deploy, Production deploy), by the phase's approver, while the phase is open (`ready`, `failed`, `changes_requested` or `awaiting_approval`). 400 for other phases, 403 for another persona, 409 when the phase is locked, running or already approved.
`POST /api/workflows/{key}/phases/{phaseId}/request-changes` body `{ "persona": "...", "comment": "required" }` → `Workflow`

Within `dev-plan`, `dev-build`, `dev-review` each phase has one agent (planner, builder, reviewer).

## Runs and live stream

`GET /api/runs/{runId}` – `Run`
```json
{ "id": "...", "workflowKey": "DEMO-101", "phase": "sme", "agent": "sme", "harness": "opencode",
  "persona": "architect", "prompt": "...", "model": "byom/qwen2.5-coder",
  "status": "running | succeeded | failed | cancelled", "startedAt": "...", "finishedAt": null,
  "durationMs": 0, "exitCode": null, "error": null,
  "metrics": { "turns": 0, "toolCalls": 0, "inputTokens": 0, "outputTokens": 0, "cost": 0.0, "failures": 0 } }
```
`GET /api/workflows/{key}/runs` – list of `Run`, newest first.

`GET /api/runs/{runId}/events` – Server-Sent Events. Every message is SSE event name `run-event` with JSON data.
Past events are replayed first, then live ones. The stream completes after `run.finished`.
```json
{ "seq": 12, "ts": "...", "type": "step | text | tool | usage | artifact | log | raw | run.started | run.finished",
  "message": "Cloning demo-orders-service",            // step, log
  "level": "info | warn | error",                       // log
  "text": "assistant text chunk",                       // text
  "tool": "bash", "detail": "git clone ...", "status": "started | completed | failed",   // tool
  "path": "sme/sme-analysis.md",                       // artifact
  "metrics": { "turns": 3, "toolCalls": 7, "inputTokens": 1200, "outputTokens": 800, "cost": 0.0, "failures": 0 },  // usage, run.finished
  "status": "succeeded | failed | cancelled"            // run.finished
}
```
`POST /api/runs/{runId}/cancel` → `Run`

## Team

`GET /api/team` → `[{ "name": "Asha Raman", "email": "asha@example.com", "role": "developer", "active": true }]`
`PUT /api/team` body: the whole list → the saved list. 400 for a bad email, a duplicate email or an unknown role (roles are persona ids). Stored in `data/team.json`; Reset demo keeps it.

Assignment:
- When a story's architecture phase is approved, or when an epic is split, each story gets the **active developer with the fewest open stories**; ties go to whoever is listed first.
- With no active developer, the story stays unassigned and a history entry says so.

`POST /api/workflows/{key}/assignee` body `{ "email": "asha@example.com" | null, "persona": "architect" }` → `Workflow` (reassign or unassign a story; not an epic).

## Artifacts

`GET /api/workflows/{key}/artifacts` → `[{ "phase": "sme", "path": "sme/sme-analysis.md", "size": 1234, "updatedAt": "..." }]`
`GET /api/workflows/{key}/artifacts/content?path=sme/sme-analysis.md` → `{ "path", "content" }`
`GET /api/workflows/{key}/files/ux/mock/index.html` → the file itself with its content type, so an HTML mock loads its own `styles.css`. It is served with `Content-Security-Policy: sandbox; script-src 'none'; default-src 'self'`, so no scripts run and nothing outside the artifact folder loads.

## Library (the AIDLC pack)

`GET /api/library?persona=architect` (persona optional; filters to what that persona uses)
```json
{ "agents":    [{ "id", "name", "description", "persona", "phase", "skills": [], "rules": [], "path": "agents/architect.md" }],
  "rules":     [{ "id": "java-spring", "title": "...", "applies": "always | globs | on-request", "globs": ["**/*.java"], "path": "rules/java-spring.md" }],
  "skills":    [{ "id": "write-adr", "name": "...", "description": "...", "path": "skills/write-adr/SKILL.md" }],
  "knowledge": [{ "id": "repos", "title": "Repository catalog", "path": "knowledge/repos.yaml" }],
  "mcp":       [{ "id": "jira", "path": "mcp/jira.json" }] }
```
`GET /api/library/file?path=rules/core.md` → `{ "path", "content" }`
`PUT /api/library/file` body `{ "path", "content" }` → `{ "path", "content" }` (publish an edit)

## Settings (bring your own model)

`GET /api/settings`
```json
{ "byom":   { "baseUrl": "http://localhost:11434/v1", "model": "qwen2.5-coder:14b", "apiKeySet": false },
  "jira":   { "baseUrl": "https://your.atlassian.net", "authType": "cloud | server", "email": "", "tokenSet": false },
  "gitlab": { "baseUrl": "https://gitlab.example.com", "tokenSet": false },
  "harness": { "default": "opencode", "opencodeCommand": "opencode", "cursorCommand": "cursor-agent", "claudeCommand": "claude",
               "opencodeModel": "opencode/big-pickle", "cursorModel": "", "claudeModel": "" },
  "workspace": { "root": "<aidlc home>/work", "keepWorkspace": false } }
```
`PUT /api/settings` – same shape; secrets go in write-only fields `byom.apiKey`, `jira.token`, `gitlab.token` (empty or missing = keep the stored value). Returns the GET shape.
`POST /api/settings/test-model` → `{ "ok": true, "message": "3 models listed" }`
`POST /api/settings/test-jira` → `{ "ok": false, "message": "401 Unauthorized" }`
`GET /api/mcp/preview?harness=opencode` → `{ "harness": "opencode", "file": "opencode.json", "content": "...json..." }`

## Monitoring

Telemetry is simulated; the rules and incidents are real. Rules come from `aidlc-pack/monitoring.yaml`, apps from `knowledge/repos.yaml`.

`GET /api/monitoring` →
```json
{ "environment": "production", "tickSeconds": 5, "simulated": true, "jiraConfigured": false,
  "faults": ["http-5xx", "memory", "cpu", "latency", "health"],
  "agent": { "id": "monitor", "name": "Monitoring agent", "persona": "devops", "status": "watching | triaging",
             "triaging": [], "lastCheckAt": "...", "appsWatched": 2,
             "rules": [{ "id": "http-5xx", "title": "High rate of 5xx responses", "metric": "errorRate", "above": 5, "unit": "%", "forPoints": 3, "severity": "critical" }],
             "events": [{ "at": "...", "kind": "incident | triage | recovered | story | info", "incident": "INC-1", "app": "...", "text": "..." }] },
  "apps": [{ "name": "demo-orders-service", "stack": "spring-boot", "kind": "service | ui", "health": "UP | DEGRADED | DOWN",
             "fault": null, "instances": 2, "instancesUp": 2,
             "healthCheck": { "path": "GET /actuator/health", "code": 200, "status": "UP", "ms": 14, "at": "..." },
             "now": { "rpm": 780, "errorRate": 0.1, "p95Ms": 190, "cpuPct": 31, "memMb": 560, "memMaxMb": 1024, "memoryPct": 54.7 },
             "series": { "t": [], "rpm": [], "errorRate": [], "p95Ms": [], "cpuPct": [], "memoryPct": [], "c2xx": [], "c3xx": [], "c4xx": [], "c5xx": [] },
             "openIncidents": ["INC-1"] }],
  "incidents": ["Incident, newest first"] }
```
`GET /api/monitoring/apps/{name}` → the app as above, plus `codes: [{ "code": 500, "count": 210, "class": "5xx" }]` and `logs: [{ "t", "level", "text" }]` (last 200 lines).
`POST /api/monitoring/apps/{name}/fault` body `{ "fault": "memory" | null, "persona": "devops" }` → start or stop a simulated problem.

`GET /api/monitoring/incidents/{id}` → `Incident`:
```json
{ "id": "INC-1", "app": "demo-orders-service", "ruleId": "http-5xx", "title": "...", "severity": "critical",
  "status": "triaging | awaiting_decision | story_created | dismissed", "openedAt": "...", "closedAt": null,
  "metric": "errorRate", "unit": "%", "threshold": 5, "value": 17.5, "peak": 21.2, "firing": true, "recoveredAt": null,
  "triage": { "agent": "monitor", "steps": [{ "at": "...", "kind": "signal | metrics | logs | changes | code | cause | plan", "text": "..." }],
              "logs": ["..."], "summary": "...", "rootCause": "...", "confidence": "High: ...", "impact": "...", "mitigation": "...",
              "fix": [], "acceptance": [], "plan": [], "storyTitle": "...", "storyRequirement": "markdown" },
  "storyKey": "DEMO-1", "storyUrl": "/workflows/DEMO-1", "jiraUrl": null, "decidedBy": "devops", "dismissReason": null }
```
`POST /api/monitoring/incidents/{id}/story` body `{ "projectKey": "DEMO", "title": "optional", "requirement": "optional markdown", "persona": "devops" }` → `Incident`.
- With Jira, it creates a Bug, or a Task if the project has no bugs, then the workflow.
- Without Jira, it creates the workflow in demo mode as the next free `<project>-<n>`.
- Only an incident in `awaiting_decision` can become a story (409 otherwise).

`POST /api/monitoring/incidents/{id}/dismiss` body `{ "persona", "reason" }` → `Incident`.
`POST /api/monitoring/incidents/{id}/triage` → `Incident` (triage again, from `awaiting_decision` or `dismissed`).

## Demo

`GET /api/demo/reset` → `{ "workflows": 3, "runs": 13, "activeRuns": 0, "uatApps": 1, "remotes": ["demo-orders-service"] }`
`POST /api/demo/reset` → `{ "workflowsRemoved", "runsRemoved", "runsCancelled", "uatStopped", "remotesReset": [], "incidentsRemoved", "errors": [] }`
This deletes workflows, runs, workspaces, UAT apps and monitoring incidents, and re-creates the sample git remotes. Settings and the team stay.

Errors: non-2xx with `{ "error": "message" }`.
