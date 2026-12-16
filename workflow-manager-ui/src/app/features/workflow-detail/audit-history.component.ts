import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { formatDateTime, relativeTime } from '../../core/format';
import { HistoryEntry } from '../../core/models';
import { PersonaService } from '../../core/persona.service';
import { IconComponent } from '../../shared/icon.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { WorkflowDetailStore } from './workflow-detail.store';

/** Audit trail from `workflow.history`, newest first. */
@Component({
  selector: 'app-audit-history',
  imports: [IconComponent, PersonaBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card">
      <header class="card-header">
        <h3><app-icon name="activity" [size]="15" /> Activity</h3>
        <span class="muted cnt">{{ history().length }}</span>
      </header>
      <ol class="tl scroll-thin">
        @for (h of items(); track $index) {
          <li>
            <app-persona-badge [personaId]="h.persona" [size]="22" />
            <div class="txt">
              <div class="l1">
                <strong>{{ personas.name(h.persona) }}</strong>
                <span class="act act-{{ actionTone(h.action) }}">{{ h.action.replace('_', ' ') }}</span>
                @if (h.phase) {
                  <span class="ph">{{ phaseTitle(h.phase) }}</span>
                }
              </div>
              @if (h.detail) {
                <div class="dt">{{ h.detail }}</div>
              }
              <div class="when" [title]="formatDateTime(h.at)">{{ relativeTime(h.at) }}</div>
            </div>
          </li>
        } @empty {
          <li class="empty">No activity yet.</li>
        }
      </ol>
    </section>
  `,
  styles: `
    .cnt {
      font-size: 12px;
    }
    .tl {
      list-style: none;
      margin: 0;
      padding: 12px 16px;
      max-height: 380px;
      overflow: auto;
    }
    li {
      position: relative;
      display: flex;
      gap: 10px;
      padding-bottom: 14px;
    }
    li:not(:last-child)::before {
      content: '';
      position: absolute;
      left: 10.5px;
      top: 26px;
      bottom: 2px;
      width: 1px;
      background: var(--border);
    }
    .txt {
      flex: 1;
      min-width: 0;
      font-size: 12.5px;
    }
    .l1 {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 6px;
    }
    .act {
      font-weight: 600;
      color: var(--ink-2);
    }
    .act-green {
      color: var(--green);
    }
    .act-amber {
      color: #c2410c;
    }
    .act-blue {
      color: var(--blue);
    }
    .act-red {
      color: var(--red);
    }
    .ph {
      color: var(--muted);
    }
    .dt {
      color: var(--ink-2);
      margin-top: 2px;
      word-break: break-word;
    }
    .when {
      font-size: 11.5px;
      color: var(--faint);
      margin-top: 2px;
    }
    .empty {
      justify-content: center;
      color: var(--muted);
      font-size: 13px;
    }
  `,
})
export class AuditHistoryComponent {
  protected readonly personas = inject(PersonaService);
  private readonly store = inject(WorkflowDetailStore);

  readonly history = input.required<HistoryEntry[]>();

  protected readonly items = computed(() => [...this.history()].sort((a, b) => (b.at ?? '').localeCompare(a.at ?? '')));
  protected readonly relativeTime = relativeTime;
  protected readonly formatDateTime = formatDateTime;

  phaseTitle(id: string): string {
    return this.store.phases().find((p) => p.id === id)?.title ?? id;
  }

  actionTone(action: string): string {
    const a = action.toLowerCase();
    if (a.includes('approv') || a.includes('succeed') || a.includes('complete')) return 'green';
    if (a.includes('change')) return 'amber';
    if (a.includes('fail') || a.includes('cancel')) return 'red';
    if (a.includes('run') || a.includes('start') || a.includes('trigger')) return 'blue';
    return 'slate';
  }
}
