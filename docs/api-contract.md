# Workflow Manager API contract (POC)

Base URL: `http://localhost:8080/api` (the Angular dev server proxies `/api` to it).
All bodies are JSON. Times are ISO-8601 strings. No auth: the UI sends the selected persona id in bodies where it matters.

## Personas, lifecycle, agents

`GET /api/personas`
```json
[{ "id": "team-lead", "name": "Team Lead", "description": "Owns the workflow, runs the SME agent",
   "color": "#2563eb", "agents": ["sme"], "approves": ["sme"] }]
```
Persona ids: `product-owner`, `team-lead`, `architect`, `developer`, `qa`, `devops`.

`GET /api/lifecycle` – ordered phases
```json
[{ "id": "sme", "title": "SME analysis", "group": "Discovery", "persona": "team-lead",
   "approver": "team-lead", "agents": ["sme"], "outputs": ["sme-analysis.md", "repos.json"],
   "description": "..." }]
```
Phase ids in order: `requirement`, `sme`, `architecture`, `dev-plan`, `dev-build`, `dev-review`, `uat-deploy`, `qa-verify`, `ready`.
`requirement` has no agents (it comes from Jira). `ready` is terminal (no agents).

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
  "requirement": "optional markdown, used when Jira is not configured", "persona": "team-lead",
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
                  "currentPhaseTitle": "Build", "phaseStatus": "running", "branch": "feature/DEMO-20-S1-...", "summary": "..." }],
  "currentPhase": "architecture", "createdAt": "...", "updatedAt": "...",
  "repos": [{ "name": "demo-orders-service", "url": "file:///...", "branch": "feature/DEMO-101-cancel-order" }],
  "phases": [{
     "id": "sme", "title": "SME analysis", "group": "Discovery", "persona": "team-lead", "approver": "team-lead",
     "agents": ["sme"], "status": "locked | ready | running | awaiting_approval | approved | changes_requested | failed",
     "startedAt": null, "completedAt": null, "approvedBy": null, "approvedAt": null,
     "runs": ["run-id-1"], "artifacts": ["sme/sme-analysis.md", "sme/repos.json"],
     "feedback": [{ "by": "team-lead", "type": "approve | changes", "comment": "...", "at": "..." }]
  }],
  "history": [{ "at": "...", "persona": "team-lead", "action": "approved", "phase": "sme", "detail": "..." }]
}
```

`POST /api/workflows/{key}/phases/{phaseId}/runs` – trigger an agent
```json
{ "agentId": "sme", "harness": "opencode", "prompt": "free text from the user", "persona": "team-lead" }
```
Returns `Run` (status `running`). 409 if the phase is not `ready | changes_requested | failed` or a run is active.

`POST /api/workflows/{key}/phases/{phaseId}/approve` body `{ "persona": "team-lead", "comment": "optional" }` → `Workflow`
`POST /api/workflows/{key}/phases/{phaseId}/request-changes` body `{ "persona": "...", "comment": "required" }` → `Workflow`

Within `dev-plan`, `dev-build`, `dev-review` each phase has one agent (planner, builder, reviewer).

## Runs and live stream

`GET /api/runs/{runId}` – `Run`
```json
{ "id": "...", "workflowKey": "DEMO-101", "phase": "sme", "agent": "sme", "harness": "opencode",
  "persona": "team-lead", "prompt": "...", "model": "byom/qwen2.5-coder",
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

## Artifacts

`GET /api/workflows/{key}/artifacts` → `[{ "phase": "sme", "path": "sme/sme-analysis.md", "size": 1234, "updatedAt": "..." }]`
`GET /api/workflows/{key}/artifacts/content?path=sme/sme-analysis.md` → `{ "path", "content" }`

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

## Demo

`GET /api/demo/reset` → `{ "workflows": 3, "runs": 13, "activeRuns": 0, "uatApps": 1, "remotes": ["demo-orders-service"] }`
`POST /api/demo/reset` → `{ "workflowsRemoved", "runsRemoved", "runsCancelled", "uatStopped", "remotesReset": [], "errors": [] }`
This deletes workflows, runs, workspaces and UAT apps, and re-creates the sample git remotes. Settings stay.

Errors: non-2xx with `{ "error": "message" }`.
