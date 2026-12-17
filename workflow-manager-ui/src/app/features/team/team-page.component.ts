import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { TeamMember, Workflow } from '../../core/models';
import { PersonaService } from '../../core/persona.service';
import { IconComponent } from '../../shared/icon.component';
import { ErrorComponent, LoadingComponent } from '../../shared/state-views.component';

/** The people stories are assigned to. Saved as one list to data/team.json on the server. */
@Component({
  selector: 'app-team-page',
  imports: [FormsModule, RouterLink, IconComponent, LoadingComponent, ErrorComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <div class="page-header">
        <div>
          <h1>Team</h1>
          <p>
            When a design is approved, each new story goes to the active developer with the fewest open stories.
            You can reassign a story from its page.
          </p>
        </div>
        <div class="row">
          @if (saveMsg(); as m) {
            <span class="save-msg" [class.ok]="m.ok" [class.bad]="!m.ok">
              <app-icon [name]="m.ok ? 'check' : 'alert'" [size]="14" /> {{ m.text }}
            </span>
          }
          @if (dirty()) {
            <button class="btn btn-ghost" type="button" (click)="load()" [disabled]="saving()">Discard</button>
          }
          <button class="btn btn-primary" type="button" (click)="save()" [disabled]="saving() || !dirty()">
            <app-icon [name]="saving() ? 'spinner' : 'save'" [size]="15" /> Save team
          </button>
        </div>
      </div>

      @if (loading()) {
        <app-loading label="Loading the team…" />
      } @else if (loadError()) {
        <app-error [message]="loadError() ?? ''" (retry)="load()" />
      } @else {
        <section class="card">
          <header class="card-header">
            <h3><app-icon name="users" [size]="15" /> Members</h3>
            <span class="tag">{{ activeDevelopers() }} active developer{{ activeDevelopers() === 1 ? '' : 's' }}</span>
          </header>
          <div class="card-body">
            @if (!members().length) {
              <p class="empty">
                Nobody yet. Add your developers: stories created after an approved design are assigned to them.
              </p>
            } @else {
              <table class="members">
                <thead>
                  <tr>
                    <th>Name</th>
                    <th>Email</th>
                    <th>Role</th>
                    <th class="c">Active</th>
                    <th class="c">Open stories</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  @for (m of members(); track $index; let i = $index) {
                    <tr [class.inactive]="!m.active">
                      <td>
                        <input class="input" placeholder="Full name" [ngModel]="m.name" (ngModelChange)="update(i, { name: $event })" />
                      </td>
                      <td>
                        <input class="input" type="email" placeholder="name@company.com" [ngModel]="m.email" (ngModelChange)="update(i, { email: $event })" />
                      </td>
                      <td>
                        <select class="select" [ngModel]="m.role" (ngModelChange)="update(i, { role: $event })">
                          @for (p of roles(); track p.id) {
                            <option [value]="p.id">{{ p.name }}</option>
                          }
                        </select>
                      </td>
                      <td class="c">
                        <input type="checkbox" [ngModel]="m.active" (ngModelChange)="update(i, { active: $event })" [attr.aria-label]="'Active: ' + m.name" />
                      </td>
                      <td class="c">
                        @if (openStories(m.email); as stories) {
                          @if (stories.length) {
                            <span class="load" [title]="stories.join(', ')">{{ stories.length }}</span>
                          } @else {
                            <span class="dim">0</span>
                          }
                        }
                      </td>
                      <td class="c">
                        <button class="btn btn-ghost btn-sm btn-icon" type="button" title="Remove" (click)="remove(i)">
                          <app-icon name="trash" [size]="14" />
                        </button>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            <button class="btn btn-secondary btn-sm add" type="button" (click)="add()">
              <app-icon name="plus" [size]="14" /> Add member
            </button>
            <p class="hint">
              Saved only on this machine (<code>data/team.json</code>), not in git. Reset demo keeps it.
              Inactive people stay on their stories but get no new ones.
            </p>
          </div>
        </section>

        @if (unassigned().length) {
          <section class="card">
            <header class="card-header">
              <h3><app-icon name="alert" [size]="15" /> Stories without a developer</h3>
            </header>
            <div class="card-body">
              <ul class="unassigned">
                @for (w of unassigned(); track w.key) {
                  <li>
                    <a [routerLink]="['/workflows', w.key]">{{ w.key }}</a> {{ w.title }}
                  </li>
                }
              </ul>
            </div>
          </section>
        }
      }
    </div>
  `,
  styles: `
    .row {
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .members {
      width: 100%;
      border-collapse: collapse;
      th {
        text-align: left;
        font-size: 11.5px;
        font-weight: 600;
        text-transform: uppercase;
        letter-spacing: 0.04em;
        color: var(--muted);
        padding: 0 8px 8px;
      }
      td {
        padding: 6px 8px;
        border-top: 1px solid var(--border);
      }
      .c {
        text-align: center;
        width: 1%;
        white-space: nowrap;
      }
      tr.inactive input:not([type='checkbox']),
      tr.inactive select {
        color: var(--muted);
      }
    }
    .load {
      display: inline-block;
      min-width: 22px;
      padding: 1px 7px;
      border-radius: 999px;
      background: var(--accent-soft, #eef2ff);
      color: var(--accent, #4f46e5);
      font-weight: 650;
      font-size: 12px;
    }
    .dim {
      color: var(--faint);
    }
    .add {
      margin-top: 14px;
    }
    .hint {
      margin: 12px 0 0;
      font-size: 12.5px;
      color: var(--muted);
    }
    .empty {
      margin: 0;
      color: var(--muted);
    }
    .unassigned {
      margin: 0;
      padding-left: 18px;
      line-height: 1.8;
    }
    .save-msg {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      font-size: 12.5px;
      font-weight: 550;
      &.ok {
        color: var(--green);
      }
      &.bad {
        color: var(--red);
      }
    }
  `,
})
export class TeamPageComponent {
  private readonly api = inject(ApiService);
  private readonly personas = inject(PersonaService);

  protected readonly members = signal<TeamMember[]>([]);
  private readonly workflows = signal<Workflow[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly dirty = signal(false);
  protected readonly saveMsg = signal<{ ok: boolean; text: string } | null>(null);

  protected readonly roles = computed(() => this.personas.personas().filter((p) => p.id !== 'product-owner'));
  protected readonly activeDevelopers = computed(
    () => this.members().filter((m) => m.active && m.role === 'developer' && m.email.trim()).length,
  );
  private readonly openByEmail = computed(() => {
    const map = new Map<string, string[]>();
    for (const w of this.workflows()) {
      if (w.assignee?.email && w.status !== 'completed') {
        map.set(w.assignee.email, [...(map.get(w.assignee.email) ?? []), w.key]);
      }
    }
    return map;
  });
  protected readonly unassigned = computed(() =>
    this.workflows().filter((w) => w.type !== 'epic' && !w.assignee && w.status !== 'completed' && this.designApproved(w)),
  );

  constructor() {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set(null);
    forkJoin({ team: this.api.team(), workflows: this.api.workflows() }).subscribe({
      next: ({ team, workflows }) => {
        this.members.set(team.map((m) => ({ ...m })));
        this.workflows.set(workflows);
        this.dirty.set(false);
        this.loading.set(false);
      },
      error: (e) => {
        this.loadError.set(apiErrorMessage(e));
        this.loading.set(false);
      },
    });
  }

  protected openStories(email: string): string[] {
    return this.openByEmail().get((email ?? '').trim().toLowerCase()) ?? [];
  }

  protected update(i: number, change: Partial<TeamMember>): void {
    this.members.update((list) => list.map((m, j) => (j === i ? { ...m, ...change } : m)));
    this.touch();
  }

  protected add(): void {
    this.members.update((list) => [...list, { name: '', email: '', role: 'developer', active: true }]);
    this.touch();
  }

  protected remove(i: number): void {
    this.members.update((list) => list.filter((_, j) => j !== i));
    this.touch();
  }

  protected save(): void {
    this.saving.set(true);
    this.saveMsg.set(null);
    this.api.saveTeam(this.members()).subscribe({
      next: (team) => {
        this.members.set(team.map((m) => ({ ...m })));
        this.saving.set(false);
        this.dirty.set(false);
        this.saveMsg.set({ ok: true, text: 'Team saved' });
      },
      error: (e) => {
        this.saving.set(false);
        this.saveMsg.set({ ok: false, text: apiErrorMessage(e) });
      },
    });
  }

  private touch(): void {
    this.dirty.set(true);
    this.saveMsg.set(null);
  }

  /** Stories get a developer once their design (architecture) is approved. */
  private designApproved(w: Workflow): boolean {
    return w.phases.some((p) => p.id === 'architecture' && p.status === 'approved');
  }
}
