import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiStatusService } from '../../core/api-status.service';
import { formatDateTime, relativeTime } from '../../core/format';
import { IconComponent } from '../../shared/icon.component';
import { EmptyComponent, ErrorComponent, LoadingComponent } from '../../shared/state-views.component';
import { StatusBadgeComponent } from '../../shared/status-badge.component';
import { ApprovalBarComponent } from './approval-bar.component';
import { ArtifactViewerComponent } from './artifact-viewer.component';
import { ArtifactsPanelComponent } from './artifacts-panel.component';
import { AuditHistoryComponent } from './audit-history.component';
import { LifecycleStepperComponent } from './lifecycle-stepper.component';
import { PhasePanelComponent } from './phase-panel.component';
import { RunConsoleComponent } from './run-console.component';
import { RunHistoryComponent } from './run-history.component';
import { WorkflowDetailStore } from './workflow-detail.store';

const POLL_MS = 5000;
/** Slower refresh when nothing runs, so approvals made elsewhere (another person or tab) still show up. */
const IDLE_POLL_MS = 10000;

import { EpicStoriesComponent } from './epic-stories.component';

@Component({
  selector: 'app-workflow-detail-page',
  imports: [
    RouterLink,
    IconComponent,
    StatusBadgeComponent,
    LoadingComponent,
    ErrorComponent,
    EmptyComponent,
    LifecycleStepperComponent,
    PhasePanelComponent,
    ApprovalBarComponent,
    RunConsoleComponent,
    ArtifactsPanelComponent,
    RunHistoryComponent,
    AuditHistoryComponent,
    ArtifactViewerComponent,
    EpicStoriesComponent,
  ],
  providers: [WorkflowDetailStore],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './workflow-detail-page.component.html',
  styleUrl: './workflow-detail-page.component.scss',
})
export class WorkflowDetailPageComponent {
  protected readonly store = inject(WorkflowDetailStore);
  private readonly apiStatus = inject(ApiStatusService);

  /** Route param (withComponentInputBinding). */
  readonly key = input.required<string>();

  protected readonly formatDateTime = formatDateTime;
  protected readonly relativeTime = relativeTime;
  protected readonly requirementOpen = signal(false);

  protected readonly wf = this.store.workflow;
  protected readonly phase = this.store.selectedPhase;
  protected readonly approvedCount = computed(() => this.wf()?.phases.filter((p) => p.status === 'approved').length ?? 0);

  constructor() {
    effect(() => {
      const key = this.key();
      untracked(() => this.store.init(key));
    });

    // Reload when the backend comes back / the user hits Retry.
    let first = true;
    effect(() => {
      this.apiStatus.retryTick();
      if (first) {
        first = false;
        return;
      }
      untracked(() => (this.store.workflow() ? this.store.refresh() : this.store.load(true)));
    });

    // Poll every 5s while any phase is running (in addition to SSE), every 10s otherwise.
    // Skipped while the tab is hidden.
    effect((onCleanup) => {
      const every = this.store.anyRunning() ? POLL_MS : IDLE_POLL_MS;
      const t = setInterval(() => {
        if (document.visibilityState === 'visible') this.store.refresh();
      }, every);
      onCleanup(() => clearInterval(t));
    });

    inject(DestroyRef).onDestroy(() => this.store.closeArtifact());
  }

  scrollToConsole(): void {
    document.getElementById('run-console')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  selectPhase(id: string): void {
    this.store.selectPhase(id);
  }
}
