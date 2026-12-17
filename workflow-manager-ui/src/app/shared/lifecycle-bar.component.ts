import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { WorkflowPhase } from '../core/models';
import { statusMeta } from '../core/status';

/** Compact progress bar: one segment per phase, colored by status. */
@Component({
  selector: 'app-lifecycle-bar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="bar">
      @for (p of phases(); track p.id) {
        <span
          class="seg tone-{{ meta(p.status).tone }}"
          [class.current]="p.id === current()"
          [class.running]="p.status === 'running'"
          [class.placeholder]="p.placeholder"
          [attr.title]="p.title + ' — ' + (p.placeholder ? 'coming later' : meta(p.status).label)"
        ></span>
      }
    </div>
  `,
  styles: `
    .bar {
      display: flex;
      gap: 3px;
      height: 8px;
    }
    .seg {
      flex: 1;
      border-radius: 3px;
      background: var(--tone-bg-strong);
      transition: background 0.2s;
    }
    .seg.tone-slate { background: #e2e8f0; }
    .seg.tone-accent { background: #c7d2fe; }
    .seg.tone-blue { background: var(--blue); }
    .seg.tone-amber { background: var(--amber); }
    .seg.tone-green { background: var(--green); }
    .seg.tone-orange { background: var(--orange); }
    .seg.tone-red { background: var(--red); }
    .seg.placeholder {
      background: transparent;
      border: 1.5px dashed #cbd5e1;
    }
    .seg.current {
      outline: 2px solid var(--ink);
      outline-offset: 1px;
    }
    .seg.running {
      animation: seg-pulse 1.4s ease-in-out infinite;
    }
    @keyframes seg-pulse {
      50% { opacity: 0.45; }
    }
  `,
})
export class LifecycleBarComponent {
  readonly phases = input.required<WorkflowPhase[]>();
  readonly current = input<string | null>(null);
  protected readonly meta = statusMeta;
}
