import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { relativeTime } from '../../core/format';
import { StoryRef, Workflow } from '../../core/models';
import { AssigneeChipComponent } from '../../shared/assignee-chip.component';
import { IconComponent } from '../../shared/icon.component';
import { LifecycleBarComponent } from '../../shared/lifecycle-bar.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { StatusBadgeComponent } from '../../shared/status-badge.component';

@Component({
  selector: 'app-workflow-card',
  imports: [RouterLink, AssigneeChipComponent, IconComponent, LifecycleBarComponent, PersonaBadgeComponent, StatusBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a class="card wf" [routerLink]="['/workflows', wf().key]">
      <div class="top">
        <span class="row ids">
          <span class="key mono">{{ wf().key }}</span>
          @if (wf().type === 'epic') {
            <span class="kind epic"><app-icon name="layers" [size]="12" /> Epic</span>
          } @else if (wf().parentKey) {
            <span class="kind" [title]="'Story of epic ' + wf().parentKey + ': ' + (wf().parentTitle ?? '')">
              Story {{ wf().order }}/{{ wf().storyCount }} · {{ wf().parentKey }}
            </span>
          }
        </span>
        <app-status-badge [status]="wf().status" [small]="true" />
      </div>
      <h3>{{ wf().title || 'Untitled story' }}</h3>
      @if (wf().type === 'epic' && wf().storyRefs?.length) {
        <div class="stories">
          @for (s of wf().storyRefs; track s.key) {
            <span class="pip" [class]="'pip ' + pipTone(s)" [title]="s.key + ' · ' + s.title + ' · ' + (s.status === 'completed' ? 'ready to deploy' : s.status === 'queued' ? 'queued' : s.currentPhaseTitle)"></span>
          }
          <span class="muted">{{ storiesDone() }} of {{ wf().storyRefs!.length }} stories ready to deploy</span>
        </div>
      }

      <div class="phase">
        @if (current(); as cp) {
          <app-persona-badge [personaId]="cp.persona" [size]="22" />
          <div class="grow">
            <div class="eyebrow">Current phase</div>
            <div class="pt">{{ cp.title }}</div>
          </div>
          <app-status-badge [status]="cp.status" [small]="true" />
        } @else {
          <span class="muted">No phases</span>
        }
      </div>

      <app-lifecycle-bar [phases]="wf().phases" [current]="wf().currentPhase" />
      <div class="foot">
        <span class="muted">{{ approvedCount() }} / {{ realPhases() }} phases approved</span>
        @if (wf().type !== 'epic' && (wf().assignee || designApproved())) {
          <app-assignee-chip [assignee]="wf().assignee" />
        }
        <span class="muted row"><app-icon name="clock" [size]="13" /> {{ updated() }}</span>
      </div>
    </a>
  `,
  styles: `
    .wf {
      display: flex;
      flex-direction: column;
      gap: 14px;
      padding: 18px;
      color: inherit;
      text-decoration: none !important;
      transition: border-color 0.15s, box-shadow 0.15s, transform 0.15s;
      height: 100%;
    }
    .wf:hover {
      border-color: #c7d2fe;
      box-shadow: 0 6px 20px -8px rgb(79 70 229 / 0.25);
      transform: translateY(-1px);
    }
    .top {
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .key {
      font-size: 12px;
      font-weight: 600;
      color: var(--accent);
      background: var(--accent-soft);
      padding: 2px 8px;
      border-radius: 6px;
    }
    h3 {
      margin: 0;
      font-size: 15.5px;
      font-weight: 620;
      min-height: 2.5em;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
    .ids {
      gap: 6px;
      min-width: 0;
    }
    .kind {
      font-size: 11px;
      font-weight: 600;
      color: var(--muted);
      background: var(--surface-2);
      border: 1px solid var(--border);
      padding: 1px 7px;
      border-radius: 6px;
      display: inline-flex;
      align-items: center;
      gap: 4px;
      white-space: nowrap;
    }
    .kind.epic {
      color: #7c3aed;
      background: #f5f3ff;
      border-color: #ddd6fe;
    }
    .stories {
      display: flex;
      align-items: center;
      gap: 4px;
      font-size: 12px;
      margin-top: -6px;
    }
    .stories .muted {
      margin-left: 6px;
    }
    .pip {
      width: 18px;
      height: 6px;
      border-radius: 3px;
      background: #e2e8f0;
    }
    .pip.done {
      background: #16a34a;
    }
    .pip.active {
      background: #4f46e5;
    }
    .phase {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 10px 12px;
      border-radius: 10px;
      background: var(--surface-2);
      border: 1px solid var(--border);
    }
    .phase .eyebrow {
      font-size: 10.5px;
    }
    .pt {
      font-weight: 600;
      font-size: 13px;
    }
    .foot {
      display: flex;
      align-items: center;
      gap: 12px;
      justify-content: space-between;
      font-size: 12px;
      margin-top: -4px;
    }
  `,
})
export class WorkflowCardComponent {
  readonly wf = input.required<Workflow>();
  readonly now = input<number>(Date.now());

  protected readonly current = computed(() => {
    const w = this.wf();
    return w.phases.find((p) => p.id === w.currentPhase) ?? null;
  });
  protected readonly approvedCount = computed(() => this.wf().phases.filter((p) => p.status === 'approved').length);
  protected readonly realPhases = computed(() => this.wf().phases.filter((p) => !p.placeholder).length);
  protected readonly designApproved = computed(() =>
    this.wf().phases.some((p) => p.id === 'architecture' && p.status === 'approved'),
  );
  protected readonly updated = computed(() => relativeTime(this.wf().updatedAt, this.now()));
  protected readonly storiesDone = computed(() => (this.wf().storyRefs ?? []).filter((s) => s.status === 'completed').length);

  protected pipTone(s: StoryRef): string {
    return s.status === 'completed' ? 'done' : s.status === 'queued' ? '' : 'active';
  }
}
