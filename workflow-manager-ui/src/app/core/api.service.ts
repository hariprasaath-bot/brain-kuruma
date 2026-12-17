import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  Incident,
  MonitoredApp,
  MonitoringOverview,
  Agent,
  ApprovalRequest,
  ArtifactInfo,
  CreateWorkflowRequest,
  FileContent,
  Harness,
  JiraPreview,
  Library,
  LifecyclePhase,
  McpPreview,
  Persona,
  Run,
  Settings,
  TeamMember,
  SettingsUpdate,
  TestResult,
  TriggerRunRequest,
  Workflow,
} from './models';

export const API_BASE = '/api';

export interface DemoResetPreview {
  workflows: number;
  runs: number;
  activeRuns: number;
  uatApps: number;
  remotes: string[];
}

export interface DemoResetResult {
  workflowsRemoved: number;
  runsRemoved: number;
  runsCancelled: number;
  uatStopped: number;
  remotesReset: string[];
  errors: string[];
}

const enc = encodeURIComponent;

/** Thin typed wrapper over every endpoint in docs/api-contract.md. */
@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  // Personas, lifecycle, agents, harnesses
  personas(): Observable<Persona[]> {
    return this.http.get<Persona[]>(`${API_BASE}/personas`);
  }
  lifecycle(): Observable<LifecyclePhase[]> {
    return this.http.get<LifecyclePhase[]>(`${API_BASE}/lifecycle`);
  }
  agents(): Observable<Agent[]> {
    return this.http.get<Agent[]>(`${API_BASE}/agents`);
  }
  harnesses(): Observable<Harness[]> {
    return this.http.get<Harness[]>(`${API_BASE}/harnesses`);
  }

  // Demo
  demoResetPreview(): Observable<DemoResetPreview> {
    return this.http.get<DemoResetPreview>(`${API_BASE}/demo/reset`);
  }
  resetDemo(): Observable<DemoResetResult> {
    return this.http.post<DemoResetResult>(`${API_BASE}/demo/reset`, {});
  }

  // Workflows
  workflows(): Observable<Workflow[]> {
    return this.http.get<Workflow[]>(`${API_BASE}/workflows`);
  }
  workflow(key: string): Observable<Workflow> {
    return this.http.get<Workflow>(`${API_BASE}/workflows/${enc(key)}`);
  }
  createWorkflow(body: CreateWorkflowRequest): Observable<Workflow> {
    return this.http.post<Workflow>(`${API_BASE}/workflows`, body);
  }
  jiraPreview(key: string): Observable<JiraPreview> {
    return this.http.get<JiraPreview>(`${API_BASE}/jira/${enc(key)}`);
  }
  triggerRun(key: string, phaseId: string, body: TriggerRunRequest): Observable<Run> {
    return this.http.post<Run>(`${API_BASE}/workflows/${enc(key)}/phases/${enc(phaseId)}/runs`, body);
  }
  approve(key: string, phaseId: string, body: ApprovalRequest): Observable<Workflow> {
    return this.http.post<Workflow>(`${API_BASE}/workflows/${enc(key)}/phases/${enc(phaseId)}/approve`, body);
  }
  approveWithoutRun(key: string, phaseId: string, body: ApprovalRequest): Observable<Workflow> {
    return this.http.post<Workflow>(`${API_BASE}/workflows/${enc(key)}/phases/${enc(phaseId)}/approve-without-run`, body);
  }
  requestChanges(key: string, phaseId: string, body: Required<ApprovalRequest>): Observable<Workflow> {
    return this.http.post<Workflow>(
      `${API_BASE}/workflows/${enc(key)}/phases/${enc(phaseId)}/request-changes`,
      body,
    );
  }

  // Runs
  run(runId: string): Observable<Run> {
    return this.http.get<Run>(`${API_BASE}/runs/${enc(runId)}`);
  }
  workflowRuns(key: string): Observable<Run[]> {
    return this.http.get<Run[]>(`${API_BASE}/workflows/${enc(key)}/runs`);
  }
  cancelRun(runId: string): Observable<Run> {
    return this.http.post<Run>(`${API_BASE}/runs/${enc(runId)}/cancel`, {});
  }
  runEventsUrl(runId: string): string {
    return `${API_BASE}/runs/${enc(runId)}/events`;
  }

  // Artifacts
  artifacts(key: string): Observable<ArtifactInfo[]> {
    return this.http.get<ArtifactInfo[]>(`${API_BASE}/workflows/${enc(key)}/artifacts`);
  }
  artifactContent(key: string, path: string): Observable<FileContent> {
    return this.http.get<FileContent>(`${API_BASE}/workflows/${enc(key)}/artifacts/content`, {
      params: new HttpParams().set('path', path),
    });
  }

  // Library
  library(persona?: string | null): Observable<Library> {
    let params = new HttpParams();
    if (persona) params = params.set('persona', persona);
    return this.http.get<Library>(`${API_BASE}/library`, { params });
  }
  libraryFile(path: string): Observable<FileContent> {
    return this.http.get<FileContent>(`${API_BASE}/library/file`, { params: new HttpParams().set('path', path) });
  }
  publishLibraryFile(body: FileContent): Observable<FileContent> {
    return this.http.put<FileContent>(`${API_BASE}/library/file`, body);
  }

  // Settings
  team(): Observable<TeamMember[]> {
    return this.http.get<TeamMember[]>(`${API_BASE}/team`);
  }
  saveTeam(members: TeamMember[]): Observable<TeamMember[]> {
    return this.http.put<TeamMember[]>(`${API_BASE}/team`, members);
  }
  assign(key: string, email: string | null, persona: string): Observable<Workflow> {
    return this.http.post<Workflow>(`${API_BASE}/workflows/${enc(key)}/assignee`, { email, persona });
  }
  /** URL of an artifact as a file: an HTML mock loads its own stylesheet from here. */
  monitoring(): Observable<MonitoringOverview> {
    return this.http.get<MonitoringOverview>(`${API_BASE}/monitoring`);
  }
  monitoredApp(name: string): Observable<MonitoredApp> {
    return this.http.get<MonitoredApp>(`${API_BASE}/monitoring/apps/${enc(name)}`);
  }
  simulateFault(app: string, fault: string | null, persona: string): Observable<MonitoredApp> {
    return this.http.post<MonitoredApp>(`${API_BASE}/monitoring/apps/${enc(app)}/fault`, { fault, persona });
  }
  createIncidentStory(id: string, body: { projectKey: string; title: string; requirement: string; persona: string }): Observable<Incident> {
    return this.http.post<Incident>(`${API_BASE}/monitoring/incidents/${enc(id)}/story`, body);
  }
  dismissIncident(id: string, persona: string, reason: string): Observable<Incident> {
    return this.http.post<Incident>(`${API_BASE}/monitoring/incidents/${enc(id)}/dismiss`, { persona, reason });
  }
  retriageIncident(id: string): Observable<Incident> {
    return this.http.post<Incident>(`${API_BASE}/monitoring/incidents/${enc(id)}/triage`, {});
  }
  artifactFileUrl(key: string, path: string): string {
    return `${API_BASE}/workflows/${enc(key)}/files/${path.split('/').map(encodeURIComponent).join('/')}`;
  }

  settings(): Observable<Settings> {
    return this.http.get<Settings>(`${API_BASE}/settings`);
  }
  saveSettings(body: SettingsUpdate): Observable<Settings> {
    return this.http.put<Settings>(`${API_BASE}/settings`, body);
  }
  testModel(body?: Partial<SettingsUpdate>): Observable<TestResult> {
    return this.http.post<TestResult>(`${API_BASE}/settings/test-model`, body ?? {});
  }
  testJira(body?: Partial<SettingsUpdate>): Observable<TestResult> {
    return this.http.post<TestResult>(`${API_BASE}/settings/test-jira`, body ?? {});
  }
  mcpPreview(harness: string): Observable<McpPreview> {
    return this.http.get<McpPreview>(`${API_BASE}/mcp/preview`, { params: new HttpParams().set('harness', harness) });
  }
}

/** Extracts a human readable message from an API error (`{ error }` body per contract). */
export function apiErrorMessage(err: unknown, fallback = 'Something went wrong'): string {
  if (err instanceof HttpErrorResponse) {
    const body = err.error as unknown;
    if (body && typeof body === 'object' && 'error' in body && typeof (body as { error: unknown }).error === 'string') {
      const msg = (body as { error: string }).error;
      if ('message' in body && typeof (body as { message: unknown }).message === 'string' && (body as { message: string }).message) {
        // Spring default error bodies: { error: "Bad Request", message: "..." }
        return (body as { message: string }).message;
      }
      return msg;
    }
    if (typeof body === 'string' && body.trim() && body.length < 300) return body;
    if (isUnreachable(err)) return 'Workflow Manager API is not reachable on :8080';
    return `${err.status} ${err.statusText || fallback}`;
  }
  if (err instanceof Error) return err.message;
  return fallback;
}

/** True when the error means the backend itself is down (not an application error). */
export function isUnreachable(err: HttpErrorResponse): boolean {
  if (err.status === 0 || err.status === 502 || err.status === 503 || err.status === 504) return true;
  // The dev-server proxy answers 500 with an empty / non-JSON body when the target refuses the connection.
  if (err.status === 500) {
    const body = err.error as unknown;
    return !(body && typeof body === 'object');
  }
  return false;
}
