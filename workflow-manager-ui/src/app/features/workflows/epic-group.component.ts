import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { relativeTime } from '../../core/format';
import { Workflow } from '../../core/models';
import { AssigneeChipComponent } from '../../shared/assignee-chip.component';
import { IconComponent } from '../../shared/icon.component';
import { LifecycleBarComponent } from '../../shared/lifecycle-bar.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { StatusBadgeComponent } from '../../shared/status-badge.component';

/** An epic with its stories listed inside it, in build order. */
@Component({
  selector: 'app-epic-group',
  imports: [RouterLink, IconComponent, LifecycleBarComponent, PersonaBadgeComponent, StatusBadgeComponent, AssigneeChipComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card epic">
      <a class="head" [routerLink]="['/workflows', epic().key]">
        <div class="ids">
          <span class="key mono">{{ epic().key }}</span>
          <span class="kind"><app-icon name="layers" [size]="12" /> Epic</span>
          <app-status-badge [status]="epic().status" [small]="true" />
        </div>
        <h3>{{ epic().title || 'Untitled epic' }}</h3>
        <div class="meta">
          @if (current(); as cp) {
            <span class="cur">
              <app-persona-badge [personaId]="cp.persona" [size]="20" />
              {{ cp.title }}
              <app-status-badge [status]="cp.status" [small]="true" />
            </span>
          }
          @if (stories().length) {
            <span class="progress">
              @for (s of stories(); track s.key) {
                <span class="pip" [class.done]="s.status === 'completed'" [class.active]="s.status === 'in_progress'"></span>
              }
              {{ done() }} of {{ stories().length }} stories ready to deploy
            </span>
          }
          <span class="muted when"><app-icon name="clock" [size]="13" /> {{ updated() }}</span>
        </div>
        <app-lifecycle-bar class="bar" [phases]="epic().phases" [current]="epic().currentPhase" />
      </a>

      @if (stories().length) {
        <ol class="stories">
          @for (s of stories(); track s.key) {
            <li>
              <a class="story" [routerLink]="['/workflows', s.key]" [class.queued]="s.status === 'queued'">
                <span class="num" [class.done]="s.status === 'completed'">{{ s.order }}</span>
                <span class="sk mono">{{ s.key }}</span>
                <span class="st">{{ s.title }}</span>
                <app-assignee-chip class="who" [assignee]="s.assignee" />
                <span class="ph">
                  @if (s.status === 'queued') {
                    <span class="muted">Waits for story {{ (s.order ?? 1) - 1 }}</span>
                  } @else if (phaseOf(s); as p) {
                    <span>{{ p.title }}</span>
                    <app-status-badge [status]="p.status" [small]="true" />
                  }
                </span>
                <app-lifecycle-bar class="mini" [phases]="s.phases" [current]="s.currentPhase" />
              </a>
            </li>
          }
        </ol>
      } @else if (expectedStories()) {
        <p class="none muted">
          <app-icon name="info" [size]="14" /> The architect splits this epic into stories. They appear here, assigned to developers,
          when Architecture is approved.
        </p>
      }
    </section>
  `,
  styles: `
    :host {
      grid-column: 1 / -1;
    }
    .epic {
      padding: 0;
      overflow: hidden;
      border-color: #ddd6fe;
    }
    .head {
      display: flex;
      flex-direction: column;
      gap: 10px;
      padding: 16px 18px 14px;
      color: inherit;
      text-decoration: none !important;
      background: linear-gradient(180deg, #faf8ff, #fff);
    }
    .head:hover h3 {
      color: var(--accent);
    }
    .ids {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .key {
      font-size: 12px;
      font-weight: 600;
      color: var(--accent);
      background: var(--accent-soft);
      padding: 2px 8px;
      border-radius: 6px;
    }
    .kind {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      font-size: 11px;
      font-weight: 600;
      color: #7c3aed;
      background: #f5f3ff;
      border: 1px solid #ddd6fe;
      padding: 1px 7px;
      border-radius: 6px;
    }
    h3 {
      margin: 0;
      font-size: 16.5px;
      font-weight: 650;
    }
    .meta {
      display: flex;
      align-items: center;
      gap: 18px;
      flex-wrap: wrap;
      font-size: 12.5px;
    }
    .cur {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      font-weight: 600;
    }
    .progress {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      color: var(--muted);
    }
    .pip {
      width: 16px;
      height: 6px;
      border-radius: 3px;
      background: #e2e8f0;
      &.done {
        background: var(--green);
      }
      &.active {
        background: var(--accent);
      }
      &:last-of-type {
        margin-right: 6px;
      }
    }
    .when {
      margin-left: auto;
      display: inline-flex;
      align-items: center;
      gap: 4px;
    }
    .bar {
      display: block;
      max-width: 520px;
    }
    .stories {
      list-style: none;
      margin: 0;
      padding: 4px 0;
      border-top: 1px solid var(--border);
    }
    .story {
      display: grid;
      grid-template-columns: 26px 118px minmax(0, 1fr) 170px 210px 150px;
      align-items: center;
      gap: 14px;
      padding: 9px 18px;
      color: inherit;
      text-decoration: none !important;
      font-size: 13px;
    }
    .story:hover {
      background: var(--surface-2);
    }
    .story.queued {
      color: var(--muted);
    }
    .num {
      display: inline-grid;
      place-items: center;
      width: 22px;
      height: 22px;
      border-radius: 50%;
      background: #e2e8f0;
      font-size: 11px;
      font-weight: 700;
      &.done {
        background: var(--green);
        color: #fff;
      }
    }
    .sk {
      font-size: 12px;
      font-weight: 600;
      color: var(--accent);
    }
    .st {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      font-weight: 550;
    }
    .ph {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      white-space: nowrap;
    }
    .mini {
      display: block;
    }
    .none {
      display: flex;
      align-items: center;
      gap: 6px;
      margin: 0;
      padding: 12px 18px 14px;
      border-top: 1px solid var(--border);
      font-size: 12.5px;
    }
    @media (max-width: 1100px) {
      .story {
        grid-template-columns: 26px 110px minmax(0, 1fr) 150px;
      }
      .ph,
      .mini {
        display: none;
      }
    }
  `,
})
export class EpicGroupComponent {
  readonly epic = input.required<Workflow>();
  /** The epic's stories (full workflows), in build order. */
  readonly stories = input<Workflow[]>([]);
  readonly now = input<number>(Date.now());

  protected readonly current = computed(() => {
    const w = this.epic();
    return w.phases.find((p) => p.id === w.currentPhase) ?? null;
  });
  protected readonly done = computed(() => this.stories().filter((s) => s.status === 'completed').length);
  protected readonly updated = computed(() => relativeTime(this.epic().updatedAt, this.now()));
  protected readonly expectedStories = computed(() => this.epic().status !== 'completed');

  protected phaseOf(s: Workflow) {
    return s.phases.find((p) => p.id === s.currentPhase) ?? null;
  }
}
