import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { ApiStatusService } from '../../core/api-status.service';
import { Workflow } from '../../core/models';
import { IconComponent } from '../../shared/icon.component';
import { EmptyComponent, ErrorComponent, LoadingComponent } from '../../shared/state-views.component';
import { NewWorkflowDialogComponent } from './new-workflow-dialog.component';
import { ResetDemoDialogComponent } from './reset-demo-dialog.component';
import { WorkflowCardComponent } from './workflow-card.component';

type Filter = 'all' | 'in_progress' | 'completed';

const FLOW_STEPS = [
  { icon: 'jira', title: 'Jira story', text: 'Pull a requirement from Jira (or type one in demo mode).' },
  { icon: 'search', title: 'SME & architecture', text: 'Team Lead and Architect run agents that analyse and design.' },
  { icon: 'code', title: 'Plan · build · review', text: 'Developer agents plan, implement and review the change.' },
  { icon: 'deploy', title: 'UAT & QA', text: 'DevOps deploys to UAT, QA verifies, then it is ready to ship.' },
];

@Component({
  selector: 'app-workflows-page',
  imports: [IconComponent, WorkflowCardComponent, NewWorkflowDialogComponent, ResetDemoDialogComponent, LoadingComponent, EmptyComponent, ErrorComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <div class="page-header">
        <div>
          <h1>Workflows</h1>
          <p>Every Jira story moving through the AI-driven software factory.</p>
        </div>
        <div class="row">
          <button class="btn btn-ghost" type="button" (click)="load()" title="Refresh">
            <app-icon name="refresh" [size]="15" />
          </button>
          <button class="btn btn-secondary" type="button" (click)="resetOpen.set(true)" title="Delete all workflows and runs and re-create the sample git remotes">
            <app-icon name="rotate" [size]="15" /> Reset demo
          </button>
          <button class="btn btn-primary" type="button" (click)="dialogOpen.set(true)">
            <app-icon name="plus" [size]="16" /> New workflow
          </button>
        </div>
      </div>

      @if (workflows().length) {
        <div class="toolbar">
          <div class="segmented">
            <button type="button" [class.active]="filter() === 'all'" (click)="filter.set('all')">All · {{ workflows().length }}</button>
            <button type="button" [class.active]="filter() === 'in_progress'" (click)="filter.set('in_progress')">
              In progress · {{ counts().in_progress }}
            </button>
            <button type="button" [class.active]="filter() === 'completed'" (click)="filter.set('completed')">
              Completed · {{ counts().completed }}
            </button>
          </div>
          <div class="search">
            <app-icon name="search" [size]="15" />
            <input class="input" placeholder="Filter by key or title" [value]="query()" (input)="query.set($any($event.target).value)" />
          </div>
        </div>
      }

      @if (error() && !workflows().length) {
        <app-error [message]="error()" (retry)="load()" />
      } @else if (loading() && !workflows().length) {
        <app-loading label="Loading workflows…" />
      } @else if (!workflows().length) {
        <div class="card empty">
          <app-empty
            icon="workflow"
            title="No workflows yet"
            text="A workflow follows one Jira story through the AIDLC lifecycle. Each phase is owned by a persona who triggers an AI agent, watches it work live, and approves the result before the next phase unlocks."
          >
            <button class="btn btn-primary" type="button" (click)="dialogOpen.set(true)">
              <app-icon name="plus" [size]="16" /> Start your first workflow
            </button>
          </app-empty>
          <ol class="flow">
            @for (s of flowSteps; track s.title; let i = $index) {
              <li>
                <span class="num">{{ i + 1 }}</span>
                <app-icon [name]="s.icon" [size]="18" />
                <strong>{{ s.title }}</strong>
                <span class="muted">{{ s.text }}</span>
              </li>
            }
          </ol>
        </div>
      } @else {
        <div class="grid">
          @for (wf of visible(); track wf.key) {
            <app-workflow-card [wf]="wf" [now]="now()" />
          } @empty {
            <app-empty icon="search" title="No matching workflows" text="Try a different filter." />
          }
        </div>
      }
    </div>

    @if (dialogOpen()) {
      <app-new-workflow-dialog (closed)="dialogOpen.set(false)" />
    }
    @if (resetOpen()) {
      <app-reset-demo-dialog (closed)="resetOpen.set(false); load()" />
    }
  `,
  styles: `
    .toolbar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 16px;
      margin-bottom: 16px;
      flex-wrap: wrap;
    }
    .search {
      position: relative;
      width: 280px;
      app-icon {
        position: absolute;
        left: 11px;
        top: 10px;
        color: var(--faint);
      }
      .input {
        padding-left: 34px;
      }
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
      gap: 16px;
    }
    .empty {
      padding: 16px 24px 32px;
    }
    .flow {
      list-style: none;
      margin: 8px 0 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 12px;
    }
    .flow li {
      position: relative;
      display: flex;
      flex-direction: column;
      gap: 6px;
      padding: 16px;
      border-radius: 10px;
      border: 1px solid var(--border);
      background: var(--surface-2);
      font-size: 13px;
      color: var(--accent);
    }
    .flow strong {
      color: var(--ink);
    }
    .num {
      position: absolute;
      top: 12px;
      right: 14px;
      font-size: 12px;
      font-weight: 700;
      color: var(--faint);
    }
    @media (max-width: 1000px) {
      .flow {
        grid-template-columns: repeat(2, 1fr);
      }
    }
  `,
})
export class WorkflowsPageComponent {
  private readonly api = inject(ApiService);
  private readonly status = inject(ApiStatusService);

  protected readonly flowSteps = FLOW_STEPS;
  protected readonly workflows = signal<Workflow[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly dialogOpen = signal(false);
  protected readonly resetOpen = signal(false);
  protected readonly filter = signal<Filter>('all');
  protected readonly query = signal('');
  protected readonly now = signal(Date.now());

  protected readonly counts = computed(() => {
    const list = this.workflows();
    return {
      in_progress: list.filter((w) => w.status === 'in_progress').length,
      completed: list.filter((w) => w.status === 'completed').length,
    };
  });

  protected readonly visible = computed(() => {
    const f = this.filter();
    const q = this.query().trim().toLowerCase();
    // Keep an epic and its stories together: groups by most recent activity, then the epic, then its stories in build order.
    const latest = new Map<string, string>();
    for (const w of this.workflows()) {
      const group = w.parentKey ?? w.key;
      if ((w.updatedAt ?? '') > (latest.get(group) ?? '')) latest.set(group, w.updatedAt ?? '');
    }
    const group = (w: Workflow) => w.parentKey ?? w.key;
    return this.workflows()
      .filter((w) => f === 'all' || w.status === f)
      .filter((w) => !q || w.key.toLowerCase().includes(q) || (w.title ?? '').toLowerCase().includes(q))
      .sort(
        (a, b) =>
          (latest.get(group(b)) ?? '').localeCompare(latest.get(group(a)) ?? '') ||
          group(a).localeCompare(group(b)) ||
          (a.parentKey ? 1 : 0) - (b.parentKey ? 1 : 0) ||
          (a.order ?? 0) - (b.order ?? 0),
      );
  });

  constructor() {
    effect(() => {
      this.status.retryTick();
      untracked(() => this.load());
    });
    // Light auto-refresh so the dashboard reflects work happening elsewhere.
    const timer = setInterval(() => {
      this.now.set(Date.now());
      if (!this.loading() && this.status.reachable()) this.load(true);
    }, 15000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  load(silent = false): void {
    if (!silent) this.loading.set(true);
    this.api.workflows().subscribe({
      next: (list) => {
        this.workflows.set(list ?? []);
        this.error.set('');
        this.loading.set(false);
      },
      error: (err) => {
        if (!silent) this.error.set(apiErrorMessage(err, 'Could not load workflows'));
        this.loading.set(false);
      },
    });
  }
}
