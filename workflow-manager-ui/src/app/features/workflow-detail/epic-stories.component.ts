import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { StoryRef, Workflow } from '../../core/models';
import { AssigneeChipComponent } from '../../shared/assignee-chip.component';
import { IconComponent } from '../../shared/icon.component';
import { StatusBadgeComponent } from '../../shared/status-badge.component';

/** An epic's stories in build order: where each one is, and which one is being worked on. */
@Component({
  selector: 'app-epic-stories',
  imports: [RouterLink, AssigneeChipComponent, IconComponent, StatusBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card stories">
      <header>
        <div>
          <h2><app-icon name="layers" [size]="17" /> Stories</h2>
          <p class="muted">
            @if (refs().length) {
              The architect split {{ epic().key }} into {{ refs().length }} stories. The developer takes them through
              Plan → Ready to deploy one at a time; each builds on the branch of the one before.
            } @else {
              The architect splits the epic into stories in the Architecture phase. They appear here when that phase is approved.
            }
          </p>
        </div>
        @if (refs().length) {
          <div class="progress" [title]="done() + ' of ' + refs().length + ' ready to deploy'">
            <strong>{{ done() }}/{{ refs().length }}</strong>
            <span class="muted">ready to deploy</span>
          </div>
        }
      </header>

      @if (refs().length) {
        <ol>
          @for (s of refs(); track s.key) {
            <li [class.active]="s.key === activeKey()" [class.done]="s.status === 'completed'" [class.queued]="s.status === 'queued'">
              <span class="num">
                @if (s.status === 'completed') {
                  <app-icon name="check" [size]="14" [stroke]="2.6" />
                } @else {
                  {{ s.order }}
                }
              </span>
              <a class="main" [routerLink]="['/workflows', s.key]">
                <span class="row top">
                  <span class="key mono">{{ s.key }}</span>
                  <span class="title">{{ s.title }}</span>
                </span>
                <span class="row meta">
                  @if (s.status === 'completed') {
                    <span>Ready to deploy</span>
                  } @else if (s.status === 'queued') {
                    <span>Waits for the story before it</span>
                  } @else {
                    <span>{{ s.currentPhaseTitle }}</span>
                    @if (s.phaseStatus) {
                      <app-status-badge [status]="s.phaseStatus" [small]="true" />
                    }
                  }
                  @if (s.branch) {
                    <span class="mono branch" [title]="s.branch"><app-icon name="branch" [size]="12" /> {{ s.branch }}</span>
                  }
                </span>
              </a>
              <app-assignee-chip class="who" [assignee]="s.assignee" />
              <app-status-badge [status]="s.status" [small]="true" />
              <a class="btn btn-ghost btn-sm" [routerLink]="['/workflows', s.key]">
                Open <app-icon name="arrow-right" [size]="13" />
              </a>
            </li>
          }
        </ol>
      }
    </section>
  `,
  styles: `
    .who {
      width: 160px;
      flex: none;
    }
    .stories {
      padding: 18px 20px;
    }
    header {
      display: flex;
      justify-content: space-between;
      gap: 16px;
      align-items: flex-start;
    }
    h2 {
      margin: 0 0 4px;
      font-size: 16px;
      display: flex;
      align-items: center;
      gap: 8px;
    }
    header p {
      margin: 0;
      font-size: 13px;
      max-width: 70ch;
    }
    .progress {
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      font-size: 12px;
      white-space: nowrap;
    }
    .progress strong {
      font-size: 20px;
      line-height: 1.1;
    }
    ol {
      list-style: none;
      margin: 14px 0 0;
      padding: 0;
      display: grid;
      gap: 8px;
    }
    li {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 10px 12px;
      border: 1px solid var(--border);
      border-radius: 10px;
      background: var(--surface);
    }
    li.active {
      border-color: #c7d2fe;
      background: #f5f7ff;
      box-shadow: inset 3px 0 0 var(--accent);
    }
    li.queued {
      opacity: 0.75;
    }
    .num {
      flex: none;
      width: 26px;
      height: 26px;
      border-radius: 50%;
      display: grid;
      place-items: center;
      font-size: 12.5px;
      font-weight: 700;
      background: var(--surface-2);
      border: 1px solid var(--border);
      color: var(--muted);
    }
    li.active .num {
      background: var(--accent);
      border-color: var(--accent);
      color: #fff;
    }
    li.done .num {
      background: #16a34a;
      border-color: #16a34a;
      color: #fff;
    }
    .main {
      flex: 1;
      min-width: 0;
      color: inherit;
      text-decoration: none !important;
      display: flex;
      flex-direction: column;
      gap: 3px;
    }
    .top {
      gap: 8px;
      min-width: 0;
    }
    .key {
      font-size: 12px;
      font-weight: 600;
      color: var(--accent);
      flex: none;
    }
    .title {
      font-weight: 600;
      font-size: 13.5px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .meta {
      gap: 8px;
      font-size: 12px;
      color: var(--muted);
      flex-wrap: wrap;
    }
    .branch {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      max-width: 340px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  `,
})
export class EpicStoriesComponent {
  readonly epic = input.required<Workflow>();

  protected readonly refs = computed<StoryRef[]>(() => this.epic().storyRefs ?? []);
  protected readonly done = computed(() => this.refs().filter((s) => s.status === 'completed').length);
  /** The story being worked on: the first one that is neither done nor queued. */
  protected readonly activeKey = computed(() => this.refs().find((s) => s.status === 'in_progress')?.key ?? null);
}
