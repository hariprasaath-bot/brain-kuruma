/**
 * Typed models mirroring docs/api-contract.md exactly.
 * Ids (persona, phase, agent, harness) are kept as plain strings so the UI
 * keeps working if the backend adds new ones.
 */

export type PersonaId = string;
export type PhaseId = string;

// ---------------------------------------------------------------------------
// Personas, lifecycle, agents, harnesses
// ---------------------------------------------------------------------------

export interface Persona {
  id: PersonaId;
  name: string;
  description: string;
  color: string;
  agents: string[];
  approves: PhaseId[];
}

export interface LifecyclePhase {
  id: PhaseId;
  title: string;
  group: string | null;
  persona: PersonaId | null;
  approver: PersonaId | null;
  agents: string[];
  outputs: string[];
  description: string;
}

export interface Agent {
  id: string;
  name: string;
  description: string;
  persona: PersonaId;
  phase: PhaseId;
  skills: string[];
  rules: string[];
  outputs: string[];
  icon: string;
}

export interface Harness {
  id: string;
  name: string;
  available: boolean;
  supportsByom: boolean;
  note: string;
}

// ---------------------------------------------------------------------------
// Workflows
// ---------------------------------------------------------------------------

export type WorkflowStatus = 'in_progress' | 'completed' | 'queued';
export type WorkflowType = 'story' | 'epic';

export type PhaseStatus =
  | 'locked'
  | 'ready'
  | 'running'
  | 'awaiting_approval'
  | 'approved'
  | 'changes_requested'
  | 'failed';

export interface Repo {
  defaultBranch?: string | null;
  name: string;
  url: string;
  branch: string;
}

export interface Feedback {
  by: PersonaId;
  type: 'approve' | 'changes';
  comment: string;
  at: string;
}

export interface WorkflowPhase {
  id: PhaseId;
  title: string;
  group: string | null;
  persona: PersonaId | null;
  approver: PersonaId | null;
  agents: string[];
  /** Shown in the lifecycle but cannot run yet (production deploy). */
  placeholder?: boolean;
  status: PhaseStatus;
  /** One line from the agent's state update (or the factory, for epic and story bookkeeping). */
  summary?: string | null;
  startedAt: string | null;
  completedAt: string | null;
  approvedBy: PersonaId | null;
  approvedAt: string | null;
  runs: string[];
  artifacts: string[];
  feedback: Feedback[];
}

export interface HistoryEntry {
  at: string;
  persona: PersonaId;
  action: string;
  phase: PhaseId;
  detail: string;
}

export interface StoryRef {
  key: string;
  title: string;
  order: number;
  status: WorkflowStatus;
  currentPhase: PhaseId;
  currentPhaseTitle: string | null;
  phaseStatus: PhaseStatus | null;
  branch: string | null;
  summary: string | null;
  assignee?: Assignee | null;
}

/** The developer who delivers a story: picked from the Team when its design is approved. */
export interface Assignee {
  name: string;
  email: string;
  assignedAt: string;
  /** 'auto' when the factory picked them, else the persona that reassigned. */
  assignedBy: string;
}

export interface TeamMember {
  name: string;
  email: string;
  /** A persona id: developer, qa, devops… Only active developers get stories. */
  role: string;
  active: boolean;
}

export interface Workflow {
  key: string;
  type?: WorkflowType;
  /** Story split from an epic: the epic, its title, this story's position and the story count. */
  parentKey?: string | null;
  parentTitle?: string | null;
  order?: number | null;
  storyCount?: number | null;
  /** Epic: its stories in build order. */
  stories?: string[];
  storyRefs?: StoryRef[];
  assignee?: Assignee | null;
  title: string;
  jiraUrl: string | null;
  requirement: string;
  status: WorkflowStatus;
  currentPhase: PhaseId;
  createdAt: string;
  updatedAt: string;
  repos: Repo[];
  phases: WorkflowPhase[];
  history: HistoryEntry[];
}

export interface CreateWorkflowRequest {
  jiraKey: string;
  title?: string;
  requirement?: string;
  persona: PersonaId;
  type?: WorkflowType;
}

export interface JiraPreview {
  key: string;
  title: string;
  description: string;
  status: string;
  url: string;
}

export interface TriggerRunRequest {
  agentId: string;
  harness: string;
  prompt: string;
  persona: PersonaId;
}

export interface ApprovalRequest {
  persona: PersonaId;
  comment?: string;
}

// ---------------------------------------------------------------------------
// Runs and live stream
// ---------------------------------------------------------------------------

export type RunStatus = 'running' | 'succeeded' | 'failed' | 'cancelled';

export interface RunMetrics {
  turns: number;
  toolCalls: number;
  inputTokens: number;
  outputTokens: number;
  cost: number;
  failures: number;
}

export interface Run {
  id: string;
  workflowKey: string;
  phase: PhaseId;
  agent: string;
  harness: string;
  persona: PersonaId;
  prompt: string;
  model: string | null;
  status: RunStatus;
  startedAt: string;
  finishedAt: string | null;
  durationMs: number;
  exitCode: number | null;
  error: string | null;
  metrics: RunMetrics;
}

export type RunEventType =
  | 'step'
  | 'text'
  | 'thinking'
  | 'tool'
  | 'usage'
  | 'artifact'
  | 'log'
  | 'raw'
  | 'run.started'
  | 'run.finished';

export type LogLevel = 'info' | 'warn' | 'error';
export type ToolStatus = 'started' | 'completed' | 'failed';

export interface RunEvent {
  seq: number;
  ts: string;
  type: RunEventType;
  /** step, log (and optionally raw / banners) */
  message?: string;
  /** log */
  level?: LogLevel;
  /** text */
  text?: string;
  /** tool */
  tool?: string;
  detail?: string;
  /** tool: started|completed|failed, run.finished: succeeded|failed|cancelled */
  status?: ToolStatus | RunStatus;
  /** artifact */
  path?: string;
  /** usage, run.finished */
  metrics?: RunMetrics;
}

// ---------------------------------------------------------------------------
// Artifacts
// ---------------------------------------------------------------------------

export interface ArtifactInfo {
  phase: PhaseId;
  path: string;
  size: number;
  updatedAt: string;
}

export interface FileContent {
  path: string;
  content: string;
}

// ---------------------------------------------------------------------------
// Library
// ---------------------------------------------------------------------------

export interface LibraryAgent {
  id: string;
  name: string;
  description: string;
  persona: PersonaId;
  phase: PhaseId;
  skills: string[];
  rules: string[];
  path: string;
}

export type RuleApplies = 'always' | 'globs' | 'on-request';

export interface LibraryRule {
  id: string;
  title: string;
  applies: RuleApplies;
  globs?: string[];
  path: string;
}

export interface LibrarySkill {
  id: string;
  name: string;
  description: string;
  path: string;
}

export interface LibraryKnowledge {
  id: string;
  title: string;
  path: string;
}

export interface LibraryMcp {
  id: string;
  path: string;
}

export interface Library {
  agents: LibraryAgent[];
  rules: LibraryRule[];
  skills: LibrarySkill[];
  knowledge: LibraryKnowledge[];
  mcp: LibraryMcp[];
}

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

export type JiraAuthType = 'cloud' | 'server';

export interface Settings {
  byom: { baseUrl: string; model: string; apiKeySet: boolean };
  jira: { baseUrl: string; authType: JiraAuthType; email: string; tokenSet: boolean };
  gitlab: { baseUrl: string; tokenSet: boolean };
  harness: {
    default: string;
    opencodeCommand: string;
    cursorCommand: string;
    claudeCommand: string;
    opencodeModel?: string;
    cursorModel?: string;
    claudeModel?: string;
  };
  workspace: { root: string; keepWorkspace: boolean };
}

/** PUT /api/settings body: GET shape plus write-only secrets (omit = keep stored value). */
export interface SettingsUpdate {
  byom: { baseUrl: string; model: string; apiKey?: string };
  jira: { baseUrl: string; authType: JiraAuthType; email: string; token?: string };
  gitlab: { baseUrl: string; token?: string };
  harness: Settings['harness'];
  workspace: Settings['workspace'];
}

export interface TestResult {
  ok: boolean;
  message: string;
}

export interface McpPreview {
  harness: string;
  file: string;
  content: string;
}

export interface ApiErrorBody {
  error: string;
}
