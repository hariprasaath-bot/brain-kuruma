import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { apiErrorMessage } from '../../core/api.service';
import { PersonaService } from '../../core/persona.service';
import { IconComponent } from '../../shared/icon.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { PhaseView, WorkflowDetailStore } from './workflow-detail.store';

/** Prominent approve / request-changes bar for a phase awaiting approval. */
@Component({
  selector: 'app-approval-bar',
  imports: [FormsModule, IconComponent, PersonaBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="bar" [class.can]="isApprover()">
      <div class="top">
        <span class="ico"><app-icon name="clock" [size]="20" /></span>
        <div class="grow">
          <div class="ttl">{{ phase().title }} is awaiting approval</div>
          <div class="sub">
            @if (isApprover()) {
              You are the approver. Review the artifacts and the run output, then decide.
            } @else {
              <strong>{{ approverName() }}</strong> must approve this phase before the workflow moves on.
            }
          </div>
        </div>
        @if (!isApprover() && phase().approver) {
          <button class="btn btn-secondary" type="button" (click)="switchToApprover()">
            <app-persona-badge [personaId]="phase().approver" [size]="20" /> Act as {{ approverName() }}
          </button>
        }
      </div>

      @if (isApprover()) {
        <div class="decide">
          <textarea
            class="textarea"
            rows="2"
            [ngModel]="comment()"
            (ngModelChange)="comment.set($event); commentMissing.set(false)"
            [class.invalid]="commentMissing()"
            placeholder="Comment — optional when approving, required when requesting changes"
          ></textarea>
          <div class="btns">
            <button class="btn btn-warn" type="button" (click)="requestChanges()" [disabled]="busy()">
              <app-icon [name]="busy() === 'changes' ? 'spinner' : 'rotate'" [size]="15" /> Request changes
            </button>
            <button class="btn btn-success btn-lg" type="button" (click)="approve()" [disabled]="busy()">
              <app-icon [name]="busy() === 'approve' ? 'spinner' : 'check'" [size]="16" [stroke]="2.2" /> Approve
            </button>
          </div>
        </div>
        @if (commentMissing()) {
          <div class="msg warn"><app-icon name="info" [size]="14" /> Tell the agent what to change — the comment is passed to the next run.</div>
        }
        @if (error()) {
          <div class="msg err"><app-icon name="alert" [size]="14" /> {{ error() }}</div>
        }
      }
    </section>
  `,
  styles: `
    .bar {
      padding: 16px 18px;
      border-radius: var(--radius-lg);
      border: 1px solid #fcd34d;
      background: linear-gradient(135deg, #fffbeb, #fff7ed);
      box-shadow: 0 4px 16px -8px rgb(217 119 6 / 0.35);
      animation: in 0.2s ease-out;
    }
    .top {
      display: flex;
      align-items: center;
      gap: 14px;
    }
    .ico {
      display: grid;
      place-items: center;
      width: 40px;
      height: 40px;
      border-radius: 50%;
      background: var(--amber);
      color: #fff;
      flex: none;
    }
    .ttl {
      font-weight: 650;
      font-size: 15px;
      color: #78350f;
    }
    .sub {
      font-size: 13px;
      color: #92400e;
    }
    .decide {
      display: flex;
      gap: 12px;
      align-items: stretch;
      margin-top: 14px;
    }
    .decide .textarea {
      min-height: 0;
      flex: 1;
      background: rgb(255 255 255 / 0.85);
      border-color: #fcd34d;
    }
    .decide .textarea.invalid {
      border-color: var(--orange);
      box-shadow: 0 0 0 3px rgb(234 88 12 / 0.18);
    }
    .btns {
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .msg {
      display: flex;
      align-items: center;
      gap: 6px;
      margin-top: 8px;
      font-size: 12.5px;
    }
    .warn {
      color: #c2410c;
    }
    .err {
      color: var(--red);
    }
    @keyframes in {
      from {
        opacity: 0;
        transform: translateY(-4px);
      }
    }
    @media (max-width: 900px) {
      .decide {
        flex-direction: column;
      }
    }
  `,
})
export class ApprovalBarComponent {
  private readonly store = inject(WorkflowDetailStore);
  private readonly personas = inject(PersonaService);

  readonly phase = input.required<PhaseView>();

  protected readonly comment = signal('');
  protected readonly commentMissing = signal(false);
  protected readonly busy = signal<'approve' | 'changes' | null>(null);
  protected readonly error = signal('');

  protected readonly isApprover = computed(() => this.phase().approver === this.personas.selectedId());
  protected readonly approverName = computed(() => this.personas.name(this.phase().approver));

  switchToApprover(): void {
    const id = this.phase().approver;
    if (id) this.personas.select(id);
  }

  approve(): void {
    this.run('approve');
  }

  requestChanges(): void {
    if (!this.comment().trim()) {
      this.commentMissing.set(true);
      return;
    }
    this.run('changes');
  }

  private run(kind: 'approve' | 'changes'): void {
    const persona = this.personas.selectedId();
    const phaseId = this.phase().id;
    const comment = this.comment().trim();
    this.busy.set(kind);
    this.error.set('');
    const req =
      kind === 'approve'
        ? this.store.approve(phaseId, persona, comment || undefined)
        : this.store.requestChanges(phaseId, persona, comment);
    req.subscribe({
      next: () => {
        this.busy.set(null);
        this.comment.set('');
      },
      error: (err) => {
        this.busy.set(null);
        this.error.set(apiErrorMessage(err, 'The decision could not be saved'));
        // The page may be out of date (decided elsewhere): reload so it shows the real state.
        this.store.refresh();
      },
    });
  }
}
