import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { Incident, TriageStep } from '../../core/models';
import { PersonaService } from '../../core/persona.service';
import { DialogComponent } from '../../shared/dialog.component';
import { IconComponent } from '../../shared/icon.component';
import { MarkdownViewerComponent } from '../../shared/markdown-viewer.component';

const STEP_ICON: Record<TriageStep['kind'], string> = {
  signal: 'alert',
  metrics: 'activity',
  logs: 'terminal',
  changes: 'history',
  code: 'code',
  cause: 'search',
  plan: 'plan',
};

const STEP_LABEL: Record<TriageStep['kind'], string> = {
  signal: 'Confirm the signal',
  metrics: 'Measure the impact',
  logs: 'Read the logs',
  changes: 'Check what changed',
  code: 'Find the code',
  cause: 'Root cause',
  plan: 'Plan the fix',
};

/** An incident and the monitoring agent's triage, live while it runs; ends with "Create Jira story". */
@Component({
  selector: 'app-incident-dialog',
  imports: [FormsModule, RouterLink, DialogComponent, IconComponent, MarkdownViewerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let inc = incident();
    <app-dialog [title]="inc.id + ' · ' + inc.title" [subtitle]="inc.app + ' · opened ' + time(inc.openedAt)" size="lg" (closed)="closed.emit()">
      <div class="facts">
        <span class="pill pill-sm" [class]="sevTone(inc.severity)"><app-icon name="alert" [size]="12" /> {{ inc.severity }}</span>
        <span class="pill pill-sm" [class]="statusTone(inc.status)">{{ statusLabel(inc.status) }}</span>
        @if (inc.firing) {
          <span class="firing"><span class="beat"></span> Still firing</span>
        } @else if (inc.recoveredAt) {
          <span class="recovered"><app-icon name="check" [size]="13" /> Back to normal since {{ time(inc.recoveredAt) }}</span>
        }
        <span class="muted metric">{{ valueText(inc) }}</span>
      </div>

      <h3 class="sub"><app-icon name="sparkle" [size]="15" /> Triage by the monitoring agent</h3>
      <ol class="timeline">
        @for (s of inc.triage.steps; track s.at + s.kind) {
          <li [class]="'k-' + s.kind">
            <span class="ic"><app-icon [name]="icon(s.kind)" [size]="14" /></span>
            <div>
              <div class="st">{{ label(s.kind) }} <span class="faint">{{ time(s.at) }}</span></div>
              <p>{{ s.text }}</p>
            </div>
          </li>
        }
        @if (inc.status === 'triaging') {
          <li class="working">
            <span class="ic"><app-icon name="spinner" [size]="14" /></span>
            <div><div class="st">{{ label(nextKind()) }}…</div></div>
          </li>
        }
      </ol>

      @if (inc.triage.logs.length) {
        <div class="logs-head">
          <span><app-icon name="terminal" [size]="13" /> Log excerpt</span>
          <span class="tag">Simulated</span>
        </div>
        <pre class="logs">@for (l of inc.triage.logs; track $index) {<span [class.err]="l.startsWith('ERROR') || l.startsWith(' ')" [class.warn]="l.startsWith('WARN')">{{ l }}</span>
}</pre>
      }

      @if (inc.triage.rootCause) {
        <div class="findings">
          <section class="card finding cause">
            <h4>Root cause <span class="pill pill-sm tone-slate">{{ confidenceWord(inc.triage.confidence) }} confidence</span></h4>
            <p>{{ inc.triage.rootCause }}</p>
            <p class="faint small">{{ inc.triage.confidence }}</p>
          </section>
          <section class="card finding">
            <h4>Impact</h4>
            <p>{{ inc.triage.impact }}</p>
            <h4>Mitigation now</h4>
            <p>{{ inc.triage.mitigation }}</p>
          </section>
          <section class="card finding">
            <h4>Fix</h4>
            <ul>@for (f of inc.triage.fix; track $index) { <li>{{ f }}</li> }</ul>
          </section>
          <section class="card finding">
            <h4>Plan</h4>
            <ol>@for (p of inc.triage.plan; track $index) { <li>{{ p }}</li> }</ol>
          </section>
        </div>
      }

      @if (inc.status === 'awaiting_decision') {
        <section class="card story">
          <div class="story-head">
            <span class="ic-jira"><app-icon name="jira" [size]="16" /></span>
            <div>
              <h4>Create a Jira story for this fix?</h4>
              <p class="muted small">
                @if (jiraConfigured()) {
                  Creates an issue in the Jira project below, then a factory workflow for it starting at SME.
                } @else {
                  Jira isn't configured, so the story is created in the factory only, in demo mode, as the next free key in this project.
                }
              </p>
            </div>
          </div>
          <div class="story-form">
            <label class="field project">
              <span>Jira project</span>
              <input class="input mono" [(ngModel)]="project" maxlength="20" />
            </label>
            <label class="field grow">
              <span>Story title</span>
              <input class="input" [(ngModel)]="storyTitle" />
            </label>
          </div>
          <details class="req">
            <summary>Story description (from the triage)</summary>
            <app-markdown-viewer [content]="inc.triage.storyRequirement ?? ''" />
          </details>
        </section>
      } @else if (inc.status === 'story_created') {
        <div class="callout callout-green done">
          <app-icon name="check" [size]="16" />
          <div>
            Story <a [routerLink]="['/workflows', inc.storyKey]" (click)="closed.emit()"><strong>{{ inc.storyKey }}</strong></a>
            created{{ inc.decidedBy ? ' by ' + inc.decidedBy : '' }}.
            @if (inc.jiraUrl) {
              <a [href]="inc.jiraUrl" target="_blank" rel="noopener">Open in Jira <app-icon name="external" [size]="12" /></a>
            } @else {
              It exists in the factory only (demo mode).
            }
          </div>
        </div>
      } @else if (inc.status === 'dismissed') {
        <div class="callout callout-slate done">
          <app-icon name="x" [size]="16" />
          <div>Dismissed{{ inc.decidedBy ? ' by ' + inc.decidedBy : '' }}{{ inc.dismissReason ? ': ' + inc.dismissReason : '.' }}</div>
        </div>
      }

      @if (error()) {
        <div class="callout callout-red"><app-icon name="alert" [size]="15" /> {{ error() }}</div>
      }

      <div dialog-footer class="footer">
        @if (inc.status === 'awaiting_decision') {
          @if (dismissing()) {
            <input class="input reason" [(ngModel)]="reason" placeholder="Why? (optional)" />
            <button class="btn btn-ghost" type="button" (click)="dismissing.set(false)">Cancel</button>
            <button class="btn btn-secondary" type="button" (click)="dismiss()" [disabled]="busy()">Dismiss incident</button>
          } @else {
            <button class="btn btn-ghost" type="button" (click)="dismissing.set(true)">Dismiss</button>
            <button class="btn btn-ghost" type="button" (click)="retriage()" [disabled]="busy()">
              <app-icon name="rotate" [size]="14" /> Triage again
            </button>
            <span class="grow"></span>
            <button class="btn btn-primary" type="button" (click)="createStory()" [disabled]="busy() || !project.trim() || !storyTitle.trim()">
              <app-icon [name]="busy() ? 'spinner' : 'jira'" [size]="15" /> Create Jira story
            </button>
          }
        } @else if (inc.status === 'dismissed') {
          <button class="btn btn-secondary" type="button" (click)="retriage()" [disabled]="busy()">
            <app-icon name="rotate" [size]="14" /> Triage again
          </button>
          <span class="grow"></span>
          <button class="btn btn-primary" type="button" (click)="closed.emit()">Close</button>
        } @else {
          <span class="grow"></span>
          <button class="btn btn-primary" type="button" (click)="closed.emit()">Close</button>
        }
      </div>
    </app-dialog>
  `,
  styles: `
    .facts { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 18px; }
    .metric { font-size: 13px; }
    .firing { display: inline-flex; align-items: center; gap: 6px; font-size: 12.5px; font-weight: 600; color: #b91c1c; }
    .beat { width: 8px; height: 8px; border-radius: 50%; background: #dc3c3d; animation: beat 1.2s infinite; }
    @keyframes beat { 50% { box-shadow: 0 0 0 5px rgb(220 60 61 / 0.18); } }
    .recovered { display: inline-flex; align-items: center; gap: 5px; font-size: 12.5px; font-weight: 600; color: #15803d; }
    .sub { display: flex; align-items: center; gap: 7px; font-size: 13.5px; margin: 0 0 10px; color: var(--ink); }
    .timeline { list-style: none; margin: 0 0 16px; padding: 0; display: flex; flex-direction: column; }
    .timeline li { display: grid; grid-template-columns: 28px 1fr; gap: 10px; position: relative; padding-bottom: 12px; }
    .timeline li::before { content: ''; position: absolute; left: 13px; top: 28px; bottom: 0; width: 2px; background: var(--border); }
    .timeline li:last-child::before { display: none; }
    .ic { width: 28px; height: 28px; border-radius: 50%; display: grid; place-items: center; background: var(--surface-3); color: var(--ink-2); }
    .k-signal .ic { background: #fef2f2; color: #b91c1c; }
    .k-cause .ic { background: var(--accent-soft); color: var(--accent); }
    .k-plan .ic { background: #f0fdf4; color: #15803d; }
    .working .ic { background: var(--accent-soft); color: var(--accent); }
    .st { font-size: 12.5px; font-weight: 650; color: var(--ink); padding-top: 5px; display: flex; gap: 8px; align-items: baseline; }
    .st .faint { font-weight: 500; font-size: 11px; }
    .timeline p { margin: 3px 0 0; font-size: 13px; color: var(--ink-2); line-height: 1.5; }
    .logs-head { display: flex; align-items: center; justify-content: space-between; font-size: 12px; font-weight: 600; color: var(--muted); margin-bottom: 6px; }
    .logs-head span:first-child { display: inline-flex; align-items: center; gap: 6px; }
    .logs {
      margin: 0 0 16px; padding: 12px 14px; border-radius: var(--radius); background: var(--console-bg); color: var(--console-text);
      font: 12px/1.6 var(--mono); overflow-x: auto; white-space: pre;
      .err { color: #fca5a5; }
      .warn { color: #fcd34d; }
    }
    .findings { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin-bottom: 16px; }
    .finding { padding: 14px 16px; box-shadow: none; }
    .finding h4 { margin: 0 0 6px; font-size: 12.5px; text-transform: uppercase; letter-spacing: 0.04em; color: var(--muted); display: flex; gap: 8px; align-items: center; }
    .finding h4 + p, .finding p { margin: 0 0 10px; font-size: 13px; line-height: 1.55; color: var(--ink-2); }
    .finding p:last-child { margin-bottom: 0; }
    .finding ul, .finding ol { margin: 0; padding-left: 18px; font-size: 13px; line-height: 1.55; color: var(--ink-2); }
    .finding li + li { margin-top: 4px; }
    .cause { border-color: #c7d2fe; background: #fafaff; }
    .small { font-size: 12px; }
    .story { padding: 16px; border-color: #bfdbfe; background: #f8fbff; box-shadow: none; }
    .story-head { display: flex; gap: 12px; align-items: flex-start; }
    .story-head h4 { margin: 2px 0 2px; font-size: 14px; }
    .story-head p { margin: 0; }
    .ic-jira { width: 32px; height: 32px; border-radius: 8px; background: #2563eb; color: #fff; display: grid; place-items: center; flex: none; }
    .story-form { display: flex; gap: 12px; margin-top: 14px; }
    .project { width: 130px; }
    .req { margin-top: 12px; font-size: 13px; }
    .req summary { cursor: pointer; color: var(--accent); font-weight: 600; }
    .req app-markdown-viewer { display: block; margin-top: 8px; padding: 12px 14px; background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius); max-height: 320px; overflow: auto; }
    .done { display: flex; gap: 10px; align-items: flex-start; }
    .done a { font-weight: 600; }
    .footer { display: flex; gap: 8px; align-items: center; width: 100%; }
    .reason { flex: 1; }
  `,
})
export class IncidentDialogComponent {
  readonly incident = input.required<Incident>();
  readonly jiraConfigured = input(false);
  readonly closed = output<void>();
  readonly changed = output<Incident>();

  private readonly api = inject(ApiService);
  private readonly personas = inject(PersonaService);

  protected project = 'DEMO';
  protected storyTitle = '';
  protected reason = '';
  protected readonly busy = signal(false);
  protected readonly dismissing = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly nextKind = computed<TriageStep['kind']>(() => {
    const order: TriageStep['kind'][] = ['signal', 'metrics', 'logs', 'changes', 'code', 'cause', 'plan'];
    return order[Math.min(order.length - 1, this.incident().triage.steps.length)];
  });

  constructor() {
    let seededFor = '';
    effect(() => {
      const inc = this.incident();
      const key = inc.id + ':' + (inc.triage.storyTitle ?? '');
      if (key !== seededFor && inc.triage.storyTitle) {
        seededFor = key;
        this.storyTitle = inc.triage.storyTitle;
      }
    });
  }

  protected icon(kind: TriageStep['kind']): string {
    return STEP_ICON[kind] ?? 'dot';
  }

  protected label(kind: TriageStep['kind']): string {
    return STEP_LABEL[kind] ?? kind;
  }

  protected time(iso: string | null): string {
    return iso ? new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' }) : '';
  }

  protected valueText(inc: Incident): string {
    if (!inc.unit) return 'Health check failing';
    const f = (v: number) => (inc.unit === 'ms' ? `${Math.round(v).toLocaleString()} ms` : `${v.toFixed(1)}${inc.unit}`);
    return `${f(inc.value)} when opened, peak ${f(inc.peak)}, alert above ${f(inc.threshold)}`;
  }

  protected sevTone(s: string): string {
    return 'pill pill-sm ' + (s === 'critical' ? 'tone-red' : s === 'serious' ? 'tone-orange' : 'tone-amber');
  }

  protected statusTone(s: string): string {
    return 'pill pill-sm ' + ({ triaging: 'tone-accent', awaiting_decision: 'tone-amber', story_created: 'tone-green', dismissed: 'tone-slate' } as Record<string, string>)[s];
  }

  protected statusLabel(s: string): string {
    return ({ triaging: 'Triaging', awaiting_decision: 'Needs a decision', story_created: 'Story created', dismissed: 'Dismissed' } as Record<string, string>)[s] ?? s;
  }

  protected confidenceWord(c: string | null): string {
    return (c ?? '').split(':')[0] || 'Unknown';
  }

  protected createStory(): void {
    this.run(this.api.createIncidentStory(this.incident().id, {
      projectKey: this.project.trim(),
      title: this.storyTitle.trim(),
      requirement: '',
      persona: this.personas.selectedId(),
    }));
  }

  protected dismiss(): void {
    this.run(this.api.dismissIncident(this.incident().id, this.personas.selectedId(), this.reason));
    this.dismissing.set(false);
  }

  protected retriage(): void {
    this.run(this.api.retriageIncident(this.incident().id));
  }

  private run(call: ReturnType<ApiService['retriageIncident']>): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (inc) => {
        this.busy.set(false);
        this.changed.emit(inc);
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiErrorMessage(err, 'That did not work'));
      },
    });
  }
}
