import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { CatalogService } from '../../core/catalog.service';
import { ArtifactInfo, Run, Workflow, WorkflowPhase } from '../../core/models';

/** Workflow phase enriched with static lifecycle info (description, outputs). */
export interface PhaseView extends WorkflowPhase {
  description: string;
  outputs: string[];
  index: number;
}

export interface ArtifactViewerState {
  path: string;
  content: string | null;
  loading: boolean;
  error: string | null;
}

/**
 * Page-scoped state for the workflow detail screen. Provided by WorkflowDetailPageComponent
 * and injected by its child components (stepper, panel, console, side panels).
 */
@Injectable()
export class WorkflowDetailStore {
  private readonly api = inject(ApiService);
  private readonly catalog = inject(CatalogService);

  readonly key = signal('');
  readonly workflow = signal<Workflow | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly notFound = signal(false);

  readonly runs = signal<Run[]>([]);
  readonly runsLoading = signal(false);
  readonly artifacts = signal<ArtifactInfo[]>([]);
  readonly artifactsLoading = signal(false);

  readonly selectedPhaseId = signal<string | null>(null);
  readonly consoleRunId = signal<string | null>(null);
  readonly viewer = signal<ArtifactViewerState | null>(null);

  readonly phases = computed<PhaseView[]>(() => {
    const wf = this.workflow();
    if (!wf) return [];
    return wf.phases.map((p, index) => {
      const lc = this.catalog.phase(p.id);
      return { ...p, description: lc?.description ?? '', outputs: lc?.outputs ?? [], index };
    });
  });

  readonly selectedPhase = computed<PhaseView | null>(() => {
    const id = this.selectedPhaseId() ?? this.workflow()?.currentPhase;
    const list = this.phases();
    return list.find((p) => p.id === id) ?? list[0] ?? null;
  });

  readonly activeRun = computed(() => this.runs().find((r) => r.status === 'running') ?? null);

  readonly anyRunning = computed(
    () => !!this.activeRun() || !!this.workflow()?.phases.some((p) => p.status === 'running'),
  );

  /** Load everything for a new key (first visit / route change). */
  init(key: string): void {
    this.key.set(key);
    this.workflow.set(null);
    this.runs.set([]);
    this.artifacts.set([]);
    this.selectedPhaseId.set(null);
    this.consoleRunId.set(null);
    this.viewer.set(null);
    this.notFound.set(false);
    this.load(true);
  }

  load(initial = false): void {
    const key = this.key();
    if (!key) return;
    if (initial) this.loading.set(true);
    this.api.workflow(key).subscribe({
      next: (wf) => {
        this.applyWorkflow(wf);
        this.loading.set(false);
        this.error.set(null);
        if (initial) this.selectedPhaseId.set(wf.currentPhase);
        this.loadRuns(initial);
        this.loadArtifacts();
      },
      error: (err: unknown) => {
        this.loading.set(false);
        if (err instanceof HttpErrorResponse && err.status === 404) this.notFound.set(true);
        if (initial || !this.workflow()) this.error.set(apiErrorMessage(err, 'Could not load the workflow'));
      },
    });
  }

  /** Silent refresh (polling, after run finished, after approval). */
  refresh(): void {
    this.load(false);
  }

  applyWorkflow(wf: Workflow): void {
    this.workflow.set(wf);
  }

  loadRuns(pickConsoleRun = false): void {
    const key = this.key();
    this.runsLoading.set(true);
    this.api.workflowRuns(key).subscribe({
      next: (runs) => {
        this.runs.set(runs ?? []);
        this.runsLoading.set(false);
        if (!this.consoleRunId() && (pickConsoleRun || this.activeRun())) {
          const active = this.activeRun();
          const phaseId = this.selectedPhase()?.id;
          const latestForPhase = (runs ?? []).find((r) => r.phase === phaseId);
          this.consoleRunId.set(active?.id ?? latestForPhase?.id ?? null);
        }
      },
      error: () => this.runsLoading.set(false),
    });
  }

  loadArtifacts(): void {
    this.artifactsLoading.set(true);
    this.api.artifacts(this.key()).subscribe({
      next: (list) => {
        this.artifacts.set(list ?? []);
        this.artifactsLoading.set(false);
      },
      error: () => this.artifactsLoading.set(false),
    });
  }

  selectPhase(id: string): void {
    this.selectedPhaseId.set(id);
    // Show the most relevant run for that phase in the console (running first, else latest).
    const active = this.activeRun();
    if (active && active.phase === id) {
      this.consoleRunId.set(active.id);
      return;
    }
    const latest = this.runs().find((r) => r.phase === id);
    const phase = this.phases().find((p) => p.id === id);
    const fallback = phase?.runs?.length ? phase.runs[phase.runs.length - 1] : null;
    this.consoleRunId.set(latest?.id ?? fallback ?? null);
  }

  onRunTriggered(run: Run): void {
    this.runs.update((list) => [run, ...list.filter((r) => r.id !== run.id)]);
    this.consoleRunId.set(run.id);
    this.refresh();
  }

  onRunFinished(): void {
    this.refresh();
  }

  approve(phaseId: string, persona: string, comment?: string): Observable<Workflow> {
    return this.api
      .approve(this.key(), phaseId, { persona, ...(comment ? { comment } : {}) })
      .pipe(tap((wf) => this.afterDecision(wf)));
  }

  approveWithoutRun(phaseId: string, persona: string, comment?: string): Observable<Workflow> {
    return this.api
      .approveWithoutRun(this.key(), phaseId, { persona, ...(comment ? { comment } : {}) })
      .pipe(tap((wf) => this.afterDecision(wf)));
  }

  requestChanges(phaseId: string, persona: string, comment: string): Observable<Workflow> {
    return this.api
      .requestChanges(this.key(), phaseId, { persona, comment })
      .pipe(tap((wf) => this.afterDecision(wf, phaseId)));
  }

  private afterDecision(wf: Workflow, keepPhase?: string): void {
    this.applyWorkflow(wf);
    if (keepPhase) this.selectedPhaseId.set(keepPhase);
    else this.selectPhase(wf.currentPhase);
    this.loadRuns();
    this.loadArtifacts();
  }

  openArtifact(path: string): void {
    this.viewer.set({ path, content: null, loading: true, error: null });
    this.api.artifactContent(this.key(), path).subscribe({
      next: (f) => {
        if (this.viewer()?.path === path) this.viewer.set({ path, content: f.content, loading: false, error: null });
      },
      error: (err) => {
        if (this.viewer()?.path === path)
          this.viewer.set({ path, content: null, loading: false, error: apiErrorMessage(err, 'Could not load artifact') });
      },
    });
  }

  closeArtifact(): void {
    this.viewer.set(null);
  }
}
