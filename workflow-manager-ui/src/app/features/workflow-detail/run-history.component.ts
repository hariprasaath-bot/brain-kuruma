import { ChangeDetectionStrategy, Component, inject, output } from '@angular/core';
import { CatalogService } from '../../core/catalog.service';
import { compactNumber, formatDuration, relativeTime } from '../../core/format';
import { Run } from '../../core/models';
import { statusMeta } from '../../core/status';
import { IconComponent } from '../../shared/icon.component';
import { WorkflowDetailStore } from './workflow-detail.store';

/** Runs of this workflow (newest first). Clicking a run replays it in the console. */
@Component({
  selector: 'app-run-history',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card">
      <header class="card-header">
        <h3><app-icon name="history" [size]="15" /> Run history</h3>
        <button class="btn btn-ghost btn-sm btn-icon" type="button" title="Refresh" (click)="store.loadRuns()">
          <app-icon [name]="store.runsLoading() ? 'spinner' : 'refresh'" [size]="14" />
        </button>
      </header>
      <ul class="runs scroll-thin">
        @for (r of store.runs(); track r.id) {
          <li>
            <button type="button" class="run" [class.active]="store.consoleRunId() === r.id" (click)="open(r)">
              <span class="st tone-{{ meta(r.status).tone }}" [title]="meta(r.status).label">
                <app-icon [name]="meta(r.status).icon" [size]="12" [stroke]="2.4" />
              </span>
              <span class="main">
                <span class="l1">
                  <span class="ag">{{ catalog.agentName(r.agent) }}</span>
                  <span class="ph">{{ phaseTitle(r.phase) }}</span>
                </span>
                <span class="l2">
                  <span>{{ catalog.harnessName(r.harness) }}</span>
                  <span>·</span>
                  <span>{{ r.status === 'running' ? 'running' : duration(r.durationMs) }}</span>
                  @if (r.metrics) {
                    <span>·</span>
                    <span title="turns / tool calls / tokens in+out">
                      {{ r.metrics.turns }}t · {{ r.metrics.toolCalls }} tools ·
                      {{ compact(r.metrics.inputTokens + r.metrics.outputTokens) }} tok
                    </span>
                  }
                </span>
              </span>
              <span class="when">{{ relativeTime(r.startedAt) }}</span>
            </button>
          </li>
        } @empty {
          <li class="empty">No runs yet.</li>
        }
      </ul>
    </section>
  `,
  styles: `
    .runs {
      list-style: none;
      margin: 0;
      padding: 6px;
      max-height: 340px;
      overflow: auto;
    }
    .run {
      display: flex;
      align-items: flex-start;
      gap: 10px;
      width: 100%;
      padding: 8px 10px;
      border: 1px solid transparent;
      border-radius: 8px;
      background: none;
      font: inherit;
      color: inherit;
      text-align: left;
      cursor: pointer;
    }
    .run:hover {
      background: var(--surface-3);
    }
    .run.active {
      background: var(--accent-soft);
      border-color: #c7d2fe;
    }
    .st {
      display: grid;
      place-items: center;
      width: 20px;
      height: 20px;
      margin-top: 1px;
      border-radius: 50%;
      background: var(--tone-bg);
      color: var(--tone-text);
      border: 1px solid var(--tone-border);
      flex: none;
    }
    .main {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 1px;
    }
    .l1 {
      display: flex;
      gap: 6px;
      align-items: baseline;
      min-width: 0;
    }
    .ag {
      font-weight: 600;
      font-size: 13px;
      white-space: nowrap;
    }
    .ph {
      font-size: 12px;
      color: var(--muted);
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .l2 {
      display: flex;
      flex-wrap: wrap;
      gap: 4px;
      font-size: 11.5px;
      color: var(--muted);
    }
    .when {
      font-size: 11.5px;
      color: var(--faint);
      white-space: nowrap;
    }
    .empty {
      padding: 16px 10px;
      font-size: 13px;
      color: var(--muted);
      text-align: center;
    }
  `,
})
export class RunHistoryComponent {
  protected readonly store = inject(WorkflowDetailStore);
  protected readonly catalog = inject(CatalogService);
  readonly opened = output<Run>();

  protected readonly meta = statusMeta;
  protected readonly duration = formatDuration;
  protected readonly relativeTime = relativeTime;
  protected readonly compact = compactNumber;

  phaseTitle(id: string): string {
    return this.store.phases().find((p) => p.id === id)?.title ?? id;
  }

  open(r: Run): void {
    this.store.consoleRunId.set(r.id);
    this.opened.emit(r);
  }
}
