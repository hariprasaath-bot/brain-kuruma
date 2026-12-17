# AIDLC software factory – POC

A Jira story moves through the AIDLC lifecycle. At every phase a persona triggers an AI agent, watches it work live, and approves or sends it back.

```
requirement → SME → [UX design] → architecture → dev plan → dev build → dev review → UAT deploy → QA verify → ready → production deploy
   (Jira)    architect  ux engineer   architect   ───────── developer ─────────────   devops       qa               (placeholder)
```

- **UX design** is added only when the SME agent reports a UI change (`uiChange: true`).
- **Production deploy** is a placeholder screen: it shows what a release would contain, and can't run yet. DevOps can confirm a production deploy done outside the factory.
- **Approve without running the agent:** UAT deploy, QA verify, Ready to deploy and Production deploy (`manualApproval: true` in `lifecycle.yaml`) can be approved by their approver without a run, with an optional note, for work done outside the factory. It is recorded in the history and the Jira comment.
- When the design is approved, each story is **assigned to a developer** from the Team page.

| Part | What it is |
|---|---|
| `workflow-manager-ui/` | Angular 20 UI. Persona dropdown (no login), workflows, lifecycle page per story, live agent console, approvals, library, settings |
| `backend/workflow-manager-api/` | Spring Boot API on :8080. Lifecycle and gates, Jira, settings, runs the Factory CLI as a subprocess and streams its events over SSE |
| `backend/factory-cli/` | Spring Boot CLI. One agent run: fresh workspace → clone repos → compile the pack for the harness → run the harness → JSONL events on stdout → artifacts and state → clean up |
| `backend/aidlc-core/` | Shared pack loader, run contract (spec, events, metrics) and MCP renderer |
| `aidlc-pack/` | The vendor-agnostic AIDLC pack: personas, lifecycle, agents, rules, skills, knowledge base, Jira MCP |
| `samples/demo-orders-service/` | Sample Spring Boot service the agents work on (JaCoCo, actuator) |
| `samples/demo-orders-ui/` | Sample back-office UI for it (static HTML, CSS and JavaScript), which the UX designer studies |
| `docs/api-contract.md` | REST and SSE contract between the UI and the API |

No database: Jira plus files. Workflows live in `data/workflows/<KEY>/` (`workflow.json` and `docs/`, which holds the artifacts each phase hands to the next). Runs live in `data/runs/<id>/` (`spec.json`, `events.jsonl`, `run.json`, `factory-cli.log`). Settings are stored in `data/settings.json` and the team in `data/team.json`, on this machine only.

## Run it

Needs Java 21, Maven 3.9, Node 22 and git, plus at least one agent harness: OpenCode (`npm i -g opencode-ai`), Claude Code or the Cursor agent CLI.

```powershell
.\start.ps1
```

The script:
1. Checks the tools and shows which harnesses are installed.
2. Creates the local "GitLab" remote for the sample the first time (`scripts/init-sample-repo.ps1`, a bare repo in `samples/remotes/`).
3. Builds the backend when a jar is missing or the Java sources changed. Add `-Rebuild` to force a build.
4. Runs `npm install` for the UI when needed.
5. Starts the API (:8080) and the UI (:4200) in two windows, waits until both answer and opens http://localhost:4200. Add `-NoBrowser` to skip that.

Stop everything, including UAT apps, with:

```powershell
.\stop.ps1
```

If Windows blocks the scripts, run them once with `powershell -ExecutionPolicy Bypass -File .\start.ps1`. On macOS or Linux use `./start.sh`.

Manual start:

```powershell
cd backend; mvn -q package -DskipTests; cd ..
java -jar backend/workflow-manager-api/target/workflow-manager-api.jar
cd workflow-manager-ui; npm install; npm start
```

## Demo script

0. **Team page.** Add your developers (name, email, role Developer). Stories are assigned to them automatically.
1. **Persona: Architect.** Click New workflow and enter a Jira key.
   - Without Jira configured, demo mode asks for a title and requirement. Example: *DEMO-1 "Cancel an order before shipping": as a customer I want to cancel an order that has not shipped yet.*
2. **SME phase.**
   1. Pick the SME agent and a harness, add a prompt and Run.
   2. The console streams the agent: it reads `knowledge/repos.yaml`, clones the repos it needs, scans the code and writes `sme-analysis.md` and `repos.json`.
   3. The workspace is deleted afterwards.
   4. The SME also decides whether users will see a change on screen, and writes `uiChange` and `uiChangeReason` in `state-update.json`.
   5. Read the artifacts, then Approve or Request changes. Requested changes are fed back to the next run.
3. **Persona: UX Engineer (only when there is a UI change).** Approving the SME phase adds a **UX design** phase. The UX designer agent studies the UI repository (screens, design tokens, shared components) and writes:
   - `ux/design.md`: screens, flow, states, copy, styles used and notes for developers;
   - `ux/mock/index.html` and `styles.css`: a static HTML/CSS mock built from the app's own styles, with new parts outlined.

   Click the mock in the artifacts panel to preview it. It is shown in a sandbox with scripts and outside requests blocked. The architect, planner and builder all follow the design.
4. **Persona: Architect.** The Architect gets a fresh workspace and the repos chosen in the SME phase. It writes `architecture.md`, `branching.md` and ADRs, and sets the feature branch. Approving it assigns the story to the active developer with the fewest open stories; reassign it from the story's header.
5. **Persona: Developer.** Three agents run in sequence:
   - **Planning** writes `plan.md` on the architect's branch.
   - **Build** creates the branch, commits and pushes, then writes `build-report.md`.
   - **Review** pulls the branch and writes `review.md`.
6. **Persona: DevOps.** The deploy agent builds the jar. The Factory CLI starts it on a free port, waits for `/actuator/health` and records the UAT URL in `deployment.md`.
7. **Persona: QA.** The QA agent checks UAT health and the JaCoCo line coverage (70% threshold). Functional tests are bypassed in this POC. Approving moves the story to **Ready to deploy**, where DevOps confirms it can go to production. UAT deploy and QA verify can also be approved without running their agent.
8. **Production deploy** is a placeholder: its screen lists the release branch, UAT and QA results and the planned release steps, with the deploy button disabled. Once the release is done outside the factory, DevOps confirms it here.

### Epics

Choose **Epic** in New workflow to give the factory a bigger piece of work:

1. **SME, UX design (if needed) and Architecture run once for the whole epic.** The architect designs it and, with the `split-epic` skill, writes `architecture/stories.json`: ordered stories, each a vertical slice with acceptance criteria.
2. **Approving the architecture creates the stories** `<EPIC>-S1`, `-S2` and so on. Each is its own workflow that starts at **Plan**, with the epic's analysis, UX design and architecture copied in, plus `epic.md` for the big picture. Each story is assigned to a developer from the Team page, balancing open stories.
3. **The developer works the stories one by one.** Only S1 is open. When a story reaches **Ready to deploy**, the next one opens.
4. **Stories build on each other.** Story N's branch starts from story N-1's branch, so merge them in order.
5. **Stories are shown inside their epic** on the Workflows page and on the epic's page, with each one's developer, phase and branch. The epic completes when the last story is ready to deploy.

Which phases an epic runs, and where stories start, is set under `epic:` in `aidlc-pack/lifecycle.yaml`. With Jira configured, comments about a story go to its epic's issue: the stories exist only in the factory and aren't created in Jira.

To run the demo again, click **Reset demo** on the Workflows page. It:
- deletes all workflows and runs;
- stops the UAT apps and clears the workspaces;
- re-creates the sample git remotes, so feature branches are gone;
- clears monitoring incidents and stops simulated problems.

Settings, the team, the pack and Jira issues stay as they are. The API equivalent is `POST /api/demo/reset`; `GET /api/demo/reset` shows what it would remove.

At every step:
- State is written in three places: the phase artifacts (including `state-update.json`), the Workflow Manager, and a Jira comment when Jira is configured.
- Only the phase's persona can run it, and only its approver can approve it (otherwise the API answers 403).

## Monitoring

The **Monitoring** tab shows the applications listed under `apps:` in `aidlc-pack/monitoring.yaml`: by default `ioc-blocking-service`, `cti-service` and `soc-portal-ui`. Without that list, it shows every repository in `knowledge/repos.yaml`. For each app it shows:
- its health check, and DOWN, DEGRADED or UP;
- requests per minute, the 5xx rate and p95 latency;
- CPU and memory;
- HTTP status codes and a log tail.

> **The telemetry is simulated in this POC.** Each app gets a steady baseline. To see the monitoring agent work, pick an app and use **Simulate a problem**: a spike of 5xx errors, a memory leak, high CPU, slow responses or an outage. **Stop** ends it.

The **monitoring agent** (`aidlc-pack/agents/monitor.md`, DevOps persona) checks the rules in `aidlc-pack/monitoring.yaml` every 5 seconds. By default it opens an incident when, three checks in a row:
- the 5xx rate is above 5%;
- memory or CPU is above 85%;
- p95 latency is above 1.5 s.

It also opens one when the health check fails.

When a rule fires, the agent:
1. opens an incident, for example `INC-1`;
2. triages it step by step, following the `incident-triage` skill:
   - confirms the signal;
   - measures the impact;
   - reads the logs;
   - checks what changed;
   - finds the code;
   - states the root cause with a confidence level;
3. proposes a mitigation, a fix and a plan;
4. **asks you** whether to create a Jira story.

**Create Jira story** then:
- creates the issue in the project you name, when Jira is configured, and a factory workflow for it that starts at SME;
- without Jira, creates the workflow in demo mode as the next free key, for example `DEMO-1`.

**Dismiss** closes the incident with a reason. An incident shows "Still firing" until the metric has been back to normal for 30 seconds. Incidents are stored in `data/monitoring/incidents.json`.

The triage text is written per signal and per kind of app (service or UI). The optional hints on each app in `monitoring.yaml` make it speak that app's language: its domain class and noun, a field that can be missing, its data source, and a downstream system it calls. For example, block rules from the CTI feed sync, or pushes to firewall-manager. To monitor for real, replace `MonitoringService`'s simulator with readers for Prometheus, Dynatrace or Splunk, and run the monitor agent through a harness, like the lifecycle agents. The rules, the agent and the skill stay the same.

## Harnesses

The pack stays neutral, and the Factory CLI compiles it into each harness's own files per run:

| Harness | Files written in the workspace | Command | Model |
|---|---|---|---|
| OpenCode | `opencode.json` (BYOM provider, MCP, bash permissions), `.opencode/agent/<id>.md`, `.aidlc/rules/*.md` | `opencode run --format json --agent <id>` | **Bring your own model**: provider `byom` via `@ai-sdk/openai-compatible`, key from the `BYOM_API_KEY` env var |
| Cursor agent CLI | `.cursor/rules/*.mdc`, `AGENTS.md`, `.cursor/mcp.json`, `.cursor/cli.json` | `cursor-agent -p --output-format stream-json --force` | Your Cursor account |
| Claude Code | `CLAUDE.md`, `.claude/skills/`, `.mcp.json` (permissions go in `--allowedTools`) | `claude -p --output-format stream-json` | Your Claude account |

Every harness gets the same `.aidlc/task.md`. It holds the role, the persona's prompt, gate feedback, inputs, outputs and skills. Each harness's output is normalised into one event stream: step, text, tool, usage, artifact, log and run.finished, with turns, tool calls, tokens, cost and failures.

Install OpenCode with `npm i -g opencode-ai`. Then set **Settings → Bring your own model**: an OpenAI-compatible base URL (e.g. `http://localhost:11434/v1` for Ollama, or a LiteLLM gateway), the model name and an API key.

OpenCode needs an explicit model; the factory refuses to start an OpenCode run without one. Choose either:
- **Settings → Bring your own model**, for office code: your company's OpenAI-compatible gateway, with its base URL, model name and **API key**. A gateway without a key is rejected; only a local endpoint (`localhost`, for example Ollama) may run without one.
- **Settings → Harnesses → OpenCode model**: a model OpenCode itself is signed in to (`opencode auth login`; `opencode models` lists them). An example is `opencode/big-pickle`, a free hosted model for demos. Don't use it for company code.

If OpenCode says it has no API key, one of those two is missing. Settings live in `data/settings.json` on each machine and aren't in git, so a new laptop starts with neither. **Claude Code model** (`sonnet`, `opus`) and **Cursor model** work the same way; leave them empty for the harness default.

Headless rules the Factory CLI applies:
- Every OpenCode permission is allow or deny, never ask. In `opencode run`, "ask" is auto-rejected and ends the session.
- The catch-all `"*": "deny"` comes first because OpenCode applies the last matching rule.
- Agents may only leave their workspace for `samples/`, where the local demo remotes live.
- Claude Code permissions go through `--allowedTools`, because Claude ignores `.claude/settings.json` in an untrusted folder.
- Set `AIDLC_DEBUG=1` before starting the API to get OpenCode's own logs in the run console.

## Jira

Fill **Settings → Jira** with:
- **Cloud:** base URL, email and API token.
- **Server/Data Center:** base URL and a personal access token.

The API reads the story (`/rest/api/2/issue/{key}`) and comments on run results and approvals.

Agents get the Jira MCP server (`aidlc-pack/mcp/jira.json`, `uvx mcp-atlassian`), rendered per harness with environment references only. Preview it under Settings → MCP preview. Secrets never go into the pack, the workspace or URLs: the Factory CLI process gets them as environment variables.

## GitLab

Add your repositories to `aidlc-pack/knowledge/repos.yaml` (https URLs) and set **Settings → GitLab** (base URL and token). git authenticates through `GIT_CONFIG_*` environment variables (an `http.<base>.extraheader`), so tokens are never written into remotes.

## Use it on your own projects

The factory knows nothing about the demo service except what is in `aidlc-pack/`. To point it at real projects:

1. **Clone and start.** Run `.\start.ps1`. Add `-Rebuild` after pulling. If Maven says "Unable to rename ... .jar to ... .jar.original", another program still has the jar open. `start.ps1` now stops leftover factory Java processes before it builds; otherwise run `.\stop.ps1` and close any IDE running the jar. Settings, workflows and runs stay on that machine in `data/` (git-ignored), so no keys reach the repo.
2. **Connect Jira and GitLab.**
   - Settings → Jira, then **Test**. Once Jira is set, New workflow loads the story from Jira instead of demo mode.
   - Settings → GitLab: base URL and a token with `read_repository` and `write_repository`.
3. **Choose the model.**
   - OpenCode: Settings → Bring your own model, using your company's OpenAI-compatible gateway (LiteLLM, Azure OpenAI and similar).
   - Claude Code or Cursor: sign in to that CLI on the machine.
4. **Describe your repos** in `aidlc-pack/knowledge/repos.yaml`. The SME agent picks repos by their `owns` keywords, so list the domains, screens and API paths each repo owns. Delete the `demo-orders-service` entry when you no longer need the demo.
5. **Bring your rules and skills.**
   - A rule is a markdown file in `aidlc-pack/rules/` with frontmatter `id`, `title` and `applies`. `applies` is `always`, `globs` (with a `globs:` list) or `on-request`. That is the same idea as Cursor's `.mdc`, so existing Cursor rules move over by copying the body and setting `applies`.
   - A skill is `aidlc-pack/skills/<id>/SKILL.md` with `name` and `description`.
   - List them in each agent's `rules:` and `skills:`.
6. **Adjust the agents** in `aidlc-pack/agents/*.md`:
   - the prompt;
   - `capabilities.bash`, the commands the agent may run (add `gradle`, `./gradlew` or `yarn` if you use them);
   - `capabilities.write`;
   - `model: strong | fast`, mapped in `models.yaml`.
7. **Keep your knowledge** (architecture principles, coding standards, glossary) in `aidlc-pack/knowledge/`. Each file's frontmatter `personas:` list decides which personas' agents get it.

Changes made on the Library page are saved to `aidlc-pack/` and reloaded at once. Commit them like code.
