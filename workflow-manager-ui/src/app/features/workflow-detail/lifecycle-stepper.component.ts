import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { statusMeta } from '../../core/status';
import { IconComponent } from '../../shared/icon.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { PhaseView } from './workflow-detail.store';

interface Segment {
  group: string | null;
  phases: PhaseView[];
}

/**
 * Lifecycle stepper. Consecutive phases sharing a `group` (2+ phases, e.g. "Development")
 * are drawn under a bracket.
 */
@Component({
  selector: 'app-lifecycle-stepper',
  imports: [IconComponent, PersonaBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './lifecycle-stepper.component.html',
  styleUrl: './lifecycle-stepper.component.scss',
})
export class LifecycleStepperComponent {
  readonly phases = input.required<PhaseView[]>();
  readonly selectedId = input<string | null>(null);
  readonly currentId = input<string | null>(null);
  readonly phaseSelect = output<string>();

  protected readonly meta = statusMeta;

  protected readonly segments = computed<Segment[]>(() => {
    const out: Segment[] = [];
    for (const p of this.phases()) {
      const last = out[out.length - 1];
      if (last && p.group && last.group === p.group) last.phases.push(p);
      else out.push({ group: p.group, phases: [p] });
    }
    // Only brackets with 2+ phases are drawn; single-phase groups render plain.
    return out.flatMap((s) =>
      s.phases.length > 1 ? [s] : s.phases.map((p) => ({ group: null, phases: [p] }) as Segment),
    );
  });

  protected readonly lastIndex = computed(() => this.phases().length - 1);

  protected prevApproved(p: PhaseView): boolean {
    const prev = this.phases()[p.index - 1];
    return !!prev && prev.status === 'approved';
  }
}
