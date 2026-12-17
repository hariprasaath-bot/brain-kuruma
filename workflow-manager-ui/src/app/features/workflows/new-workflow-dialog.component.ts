import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { JiraPreview, WorkflowType } from '../../core/models';
import { PersonaService } from '../../core/persona.service';
import { DialogComponent } from '../../shared/dialog.component';
import { IconComponent } from '../../shared/icon.component';
import { MarkdownViewerComponent } from '../../shared/markdown-viewer.component';

type Mode = 'idle' | 'fetching' | 'preview' | 'demo';

const DEMO_REQUIREMENT = `## Story
As a customer I want to cancel an order that has not shipped yet, so that I am not charged for something I no longer need.

## Acceptance criteria
- Orders in status \`CREATED\` or \`PAID\` can be cancelled
- Cancelling a paid order triggers a refund
- Shipped orders cannot be cancelled (HTTP 409)
`;

const DEMO_EPIC = `## Epic
Customers and support need to manage an order after it is placed, not only create and pay for it.

## Scope
- A customer can cancel an order that has not shipped yet (NEW or PAID); shipped or delivered orders cannot be cancelled (HTTP 409)
- The warehouse can mark a paid order as shipped, and later as delivered; any other transition is rejected (HTTP 409)
- Support can see the status history of an order: every status change with its time

## Out of scope
- Refund payments and the UI
`;

@Component({
  selector: 'app-new-workflow-dialog',
  imports: [FormsModule, DialogComponent, IconComponent, MarkdownViewerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-dialog title="New workflow" subtitle="Start the AIDLC lifecycle from a Jira story or epic" size="md" (closed)="closed.emit()">
      <div class="stack">
        <div class="field">
          <label>Type</label>
          <div class="segmented type">
            <button type="button" [class.active]="type() === 'story'" (click)="setType('story')">
              <app-icon name="ticket" [size]="14" /> Story
            </button>
            <button type="button" [class.active]="type() === 'epic'" (click)="setType('epic')">
              <app-icon name="layers" [size]="14" /> Epic
            </button>
          </div>
          <p class="muted small hint">
            @if (type() === 'epic') {
              The epic runs SME and Architecture once. The architect splits it into stories; the developer then takes them through Plan → Ready to deploy one at a time.
            } @else {
              One story through every phase, from SME analysis to Ready to deploy.
            }
          </p>
        </div>
        <div class="field">
          <label for="jira-key">Jira issue key</label>
          <div class="row">
            <input
              id="jira-key"
              class="input mono grow"
              placeholder="DEMO-101"
              autocomplete="off"
              [ngModel]="jiraKey()"
              (ngModelChange)="onKeyChange($event)"
              (keydown.enter)="fetch()"
              autofocus
            />
            <button class="btn btn-secondary" type="button" (click)="fetch()" [disabled]="!keyValid() || mode() === 'fetching'">
              <app-icon [name]="mode() === 'fetching' ? 'spinner' : 'jira'" [size]="15" />
              Fetch from Jira
            </button>
          </div>
        </div>

        @if (mode() === 'preview' && preview(); as p) {
          <div class="preview">
            <div class="row ph">
              <span class="mono key">{{ p.key }}</span>
              @if (p.type) {
                <span class="tag">{{ p.type }}</span>
              }
              @if (p.status) {
                <span class="tag">{{ p.status }}</span>
              }
              <span class="grow"></span>
              @if (p.url) {
                <a [href]="p.url" target="_blank" rel="noopener" class="row ext">Open in Jira <app-icon name="external" [size]="13" /></a>
              }
            </div>
            <h4>{{ p.title }}</h4>
            @if (isJiraEpic(p) && type() === 'epic') {
              <p class="muted small epic-note"><app-icon name="layers" [size]="13" /> This is an Epic in Jira, so it runs as an epic: the architect will split it into stories.</p>
            } @else if (isJiraEpic(p)) {
              <p class="muted small epic-note"><app-icon name="alert" [size]="13" /> This is an Epic in Jira, but it will run as a single story and won't be split.</p>
            }
            <div class="desc"><app-markdown-viewer [content]="p.description || '_No description_'" /></div>
          </div>
        }

        @if (mode() === 'demo') {
          <div class="callout callout-amber">
            <app-icon name="info" [size]="16" />
            <div>
              <strong>Demo mode: Jira not configured.</strong>
              <div class="small">{{ jiraError() }} — enter the story manually below.</div>
            </div>
          </div>
          <div class="field">
            <label for="wf-title">Title</label>
            <input id="wf-title" class="input" placeholder="Add order cancellation" [(ngModel)]="title" />
          </div>
          <div class="field">
            <label for="wf-req">Requirement <span class="muted">(markdown)</span></label>
            <textarea id="wf-req" class="textarea mono" rows="9" [(ngModel)]="requirement"></textarea>
          </div>
        }

        @if (createError()) {
          <div class="callout callout-red"><app-icon name="alert" [size]="16" />{{ createError() }}</div>
        }
      </div>

      <ng-container dialog-footer>
        <button class="btn btn-ghost" type="button" (click)="closed.emit()">Cancel</button>
        <button class="btn btn-primary" type="button" (click)="create()" [disabled]="!canCreate()">
          <app-icon [name]="creating() ? 'spinner' : 'plus'" [size]="15" />
          Create workflow
        </button>
      </ng-container>
    </app-dialog>
  `,
  styles: `
    .preview {
      border: 1px solid var(--border);
      border-radius: 10px;
      padding: 14px 16px;
      background: var(--surface-2);
    }
    .ph {
      margin-bottom: 6px;
    }
    .key {
      font-size: 12px;
      font-weight: 600;
      color: var(--accent);
    }
    .ext {
      font-size: 12.5px;
      gap: 4px;
    }
    h4 {
      margin: 0 0 8px;
      font-size: 15px;
    }
    .desc {
      max-height: 240px;
      overflow: auto;
      font-size: 13px;
    }
    .small {
      font-size: 12.5px;
    }
    .type {
      align-self: flex-start;
    }
    .type button {
      display: inline-flex;
      align-items: center;
      gap: 6px;
    }
    .hint {
      margin: 6px 0 0;
    }
  `,
})
export class NewWorkflowDialogComponent {
  private readonly api = inject(ApiService);
  private readonly personas = inject(PersonaService);
  private readonly router = inject(Router);

  readonly closed = output<void>();

  protected readonly jiraKey = signal('');
  protected readonly type = signal<WorkflowType>('story');
  protected readonly mode = signal<Mode>('idle');
  protected readonly preview = signal<JiraPreview | null>(null);
  protected readonly jiraError = signal('');
  protected readonly creating = signal(false);
  protected readonly createError = signal('');
  protected title = '';
  protected requirement = DEMO_REQUIREMENT;

  protected readonly keyValid = computed(() => /^[A-Za-z][A-Za-z0-9_]*-\d+$/.test(this.jiraKey().trim()));
  protected readonly canCreate = computed(
    () => this.keyValid() && !this.creating() && (this.mode() === 'preview' || this.mode() === 'demo'),
  );

  onKeyChange(v: string): void {
    this.jiraKey.set(v.toUpperCase());
    if (this.mode() === 'preview') this.mode.set('idle');
  }

  fetch(): void {
    if (!this.keyValid()) return;
    const key = this.jiraKey().trim();
    this.mode.set('fetching');
    this.createError.set('');
    this.api.jiraPreview(key).subscribe({
      next: (p) => {
        this.preview.set(p);
        this.mode.set('preview');
        if (this.isJiraEpic(p)) this.setType('epic'); // an Epic in Jira is split into stories
      },
      error: (err) => {
        this.jiraError.set(apiErrorMessage(err, 'Jira is not available'));
        this.preview.set(null);
        this.mode.set('demo');
      },
    });
  }

  isJiraEpic(p: { type?: string }): boolean {
    return (p.type ?? '').trim().toLowerCase() === 'epic';
  }

  setType(type: WorkflowType): void {
    if (type === this.type()) return;
    // Swap the demo sample text, but never overwrite what the user typed.
    if (this.requirement === DEMO_REQUIREMENT || this.requirement === DEMO_EPIC) {
      this.requirement = type === 'epic' ? DEMO_EPIC : DEMO_REQUIREMENT;
    }
    this.type.set(type);
  }

  create(): void {
    if (!this.canCreate()) return;
    const key = this.jiraKey().trim();
    const demo = this.mode() === 'demo';
    this.creating.set(true);
    this.createError.set('');
    this.api
      .createWorkflow({
        jiraKey: key,
        persona: this.personas.selectedId(),
        type: this.type(),
        ...(demo ? { title: this.title.trim() || key, requirement: this.requirement } : {}),
      })
      .subscribe({
        next: (wf) => {
          this.creating.set(false);
          this.closed.emit();
          this.router.navigate(['/workflows', wf.key]);
        },
        error: (err) => {
          this.creating.set(false);
          this.createError.set(
            (err as { status?: number })?.status === 409
              ? `A workflow for ${key} already exists.`
              : apiErrorMessage(err, 'Could not create the workflow'),
          );
        },
      });
  }
}
