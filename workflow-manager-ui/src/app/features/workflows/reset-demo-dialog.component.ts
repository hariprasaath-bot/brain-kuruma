import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { ApiService, DemoResetPreview, DemoResetResult, apiErrorMessage } from '../../core/api.service';
import { DialogComponent } from '../../shared/dialog.component';
import { IconComponent } from '../../shared/icon.component';

/** Confirms and runs "Reset demo": back to an empty factory with fresh sample git remotes. */
@Component({
  selector: 'app-reset-demo-dialog',
  imports: [DialogComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-dialog title="Reset demo" subtitle="Start the demo again from a clean factory." size="sm" (closed)="close()">
      @if (result(); as r) {
        <div class="done">
          <app-icon name="check" [size]="18" />
          <div>
            <strong>The demo is reset.</strong>
            <p class="muted">
              Removed {{ r.workflowsRemoved }} workflow(s) and {{ r.runsRemoved }} run(s), stopped {{ r.uatStopped }} UAT app(s)
              @if (r.runsCancelled) { and cancelled {{ r.runsCancelled }} running agent(s)}.
              @if (r.remotesReset.length) { Fresh git remote: {{ r.remotesReset.join(', ') }}. }
            </p>
            @for (e of r.errors; track e) {
              <p class="err">{{ e }}</p>
            }
          </div>
        </div>
      } @else {
        <p>This puts the factory back to where the demo starts:</p>
        <ul class="list">
          <li><app-icon name="workflow" [size]="15" /> Deletes {{ preview()?.workflows ?? '…' }} workflow(s) and their artifacts</li>
          <li><app-icon name="history" [size]="15" /> Deletes {{ preview()?.runs ?? '…' }} run(s) and their logs</li>
          @if (preview()?.activeRuns) {
            <li class="warn"><app-icon name="stop" [size]="15" /> Cancels {{ preview()?.activeRuns }} agent run(s) in progress</li>
          }
          <li><app-icon name="deploy" [size]="15" /> Stops {{ preview()?.uatApps ?? '…' }} UAT app(s) and clears the workspaces</li>
          <li>
            <app-icon name="branch" [size]="15" /> Re-creates the sample git remote{{ (preview()?.remotes?.length ?? 0) > 1 ? 's' : '' }}
            ({{ preview()?.remotes?.join(', ') || 'none' }}) so feature branches are gone
          </li>
        </ul>
        <p class="muted small">Settings (Bring your own model, Jira, GitLab, harnesses) and the AIDLC pack are kept. Jira issues are not touched.</p>
        @if (error()) {
          <p class="err">{{ error() }}</p>
        }
      }
      <div dialog-footer>
        @if (result()) {
          <button class="btn btn-primary" type="button" (click)="close()">Done</button>
        } @else {
          <button class="btn btn-ghost" type="button" (click)="close()" [disabled]="busy()">Cancel</button>
          <button class="btn btn-danger" type="button" (click)="reset()" [disabled]="busy()">
            @if (busy()) { <app-icon name="spinner" [size]="15" /> Resetting… } @else { <app-icon name="rotate" [size]="15" /> Reset demo }
          </button>
        }
      </div>
    </app-dialog>
  `,
  styles: `
    .list { list-style: none; padding: 0; margin: 10px 0 14px; display: grid; gap: 8px; }
    .list li { display: flex; gap: 10px; align-items: flex-start; color: var(--text, #0f172a); }
    .list li app-icon { margin-top: 2px; color: var(--muted, #64748b); flex: none; }
    .list li.warn, .list li.warn app-icon { color: #b45309; }
    .small { font-size: 12.5px; }
    .err { color: #b91c1c; font-size: 13px; margin: 6px 0 0; }
    .done { display: flex; gap: 12px; align-items: flex-start; }
    .done > app-icon { color: #16a34a; margin-top: 2px; flex: none; }
    .done p { margin: 4px 0 0; }
  `,
})
export class ResetDemoDialogComponent {
  private readonly api = inject(ApiService);
  readonly closed = output<boolean>();

  protected readonly preview = signal<DemoResetPreview | null>(null);
  protected readonly result = signal<DemoResetResult | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  constructor() {
    this.api.demoResetPreview().subscribe({
      next: (p) => this.preview.set(p),
      error: (e) => this.error.set(apiErrorMessage(e, 'Could not read the demo state')),
    });
  }

  reset(): void {
    this.busy.set(true);
    this.error.set('');
    this.api.resetDemo().subscribe({
      next: (r) => {
        this.result.set(r);
        this.busy.set(false);
      },
      error: (e) => {
        this.error.set(apiErrorMessage(e, 'Reset failed'));
        this.busy.set(false);
      },
    });
  }

  close(): void {
    this.closed.emit(this.result() !== null);
  }
}
