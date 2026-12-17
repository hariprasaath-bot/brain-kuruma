import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { apiErrorMessage } from '../../core/api.service';
import { PersonaService } from '../../core/persona.service';
import { IconComponent } from '../../shared/icon.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { PhaseView, WorkflowDetailStore } from './workflow-detail.store';

/**
 * "Approve without running the agent" for phases the lifecycle marks manualApproval
 * (UAT deploy, QA verify, Ready to deploy, Production deploy): for work done outside the factory.
 */
@Component({
  selector: 'app-manual-approval',
  imports: [FormsModule, IconComponent, PersonaBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="manual">
      <div class="head">
        <span class="ico"><app-icon name="check" [size]="16" [stroke]="2.4" /></span>
        <div class="grow">
          <strong>{{ heading() }}</strong>
          <p class="muted small">
            {{ approverName() }} can approve {{ phase().title }} without running
            {{ phase().agents.length ? 'the agent' : 'anything' }}, for example when it was done outside the factory.
            The approval and your note go into the history and the Jira comment.
          </p>
        </div>
      </div>
      @if (isApprover()) {
        <div class="row-input">
          <input
            class="input"
            type="text"
            [ngModel]="note()"
            (ngModelChange)="note.set($event)"
            [placeholder]="placeholder()"
            (keydown.enter)="approve()"
          />
          <button class="btn btn-success" type="button" (click)="approve()" [disabled]="busy()">
            <app-icon [name]="busy() ? 'spinner' : 'check'" [size]="15" [stroke]="2.2" /> {{ buttonLabel() }}
          </button>
        </div>
        @if (error()) {
          <div class="err small"><app-icon name="alert" [size]="13" /> {{ error() }}</div>
        }
      } @else {
        <button class="btn btn-sm btn-secondary" type="button" (click)="switchToApprover()">
          <app-persona-badge [personaId]="phase().approver" [size]="18" /> Act as {{ approverName() }}
        </button>
      }
    </div>
  `,
  styles: `
    .manual {
      display: flex;
      flex-direction: column;
      gap: 10px;
      padding: 14px 16px;
      border: 1px dashed var(--border-strong, #c9d1de);
      border-radius: 10px;
      background: var(--surface-2, #f7f9fc);
      margin-top: 12px;
    }
    .head {
      display: flex;
      gap: 10px;
      align-items: flex-start;
    }
    .head p {
      margin: 2px 0 0;
    }
    .ico {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 28px;
      height: 28px;
      flex: none;
      border-radius: 50%;
      background: var(--green-50, #e8f7ee);
      color: var(--green-600, #13804a);
    }
    .row-input {
      display: flex;
      gap: 8px;
    }
    .row-input .input {
      flex: 1;
      min-width: 0;
    }
    .err {
      color: var(--red-600, #c0362c);
      display: flex;
      gap: 6px;
      align-items: center;
    }
  `,
})
export class ManualApprovalComponent {
  private readonly store = inject(WorkflowDetailStore);
  private readonly personas = inject(PersonaService);

  readonly phase = input.required<PhaseView>();

  protected readonly note = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected readonly isApprover = computed(() => this.phase().approver === this.personas.selectedId());
  protected readonly approverName = computed(() => this.personas.name(this.phase().approver));

  protected readonly heading = computed(() => {
    switch (this.phase().id) {
      case 'uat-deploy':
        return 'Already deployed to UAT?';
      case 'qa-verify':
        return 'Already verified by QA?';
      case 'ready':
        return 'Confirm the story is ready to deploy';
      case 'prod-deploy':
        return 'Deployed to production outside the factory?';
      default:
        return 'Approve without running the agent';
    }
  });

  protected readonly buttonLabel = computed(() => {
    switch (this.phase().id) {
      case 'ready':
        return 'Mark ready to deploy';
      case 'prod-deploy':
        return 'Confirm production deploy';
      default:
        return 'Approve without agent';
    }
  });

  protected readonly placeholder = computed(() =>
    this.phase().id === 'prod-deploy'
      ? 'Optional note: release or change ticket'
      : 'Optional note: where or how it was done',
  );

  switchToApprover(): void {
    const id = this.phase().approver;
    if (id) this.personas.select(id);
  }

  approve(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.store.approveWithoutRun(this.phase().id, this.personas.selectedId(), this.note().trim() || undefined).subscribe({
      next: () => {
        this.busy.set(false);
        this.note.set('');
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiErrorMessage(err, 'The approval could not be saved'));
        this.store.refresh();
      },
    });
  }
}
