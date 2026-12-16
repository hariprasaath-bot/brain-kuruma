import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { statusMeta } from '../core/status';
import { IconComponent } from './icon.component';

/** Pill showing a phase / run / workflow status with semantic color. */
@Component({
  selector: 'app-status-badge',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="pill tone-{{ meta().tone }}" [class.pill-sm]="small()">
      <app-icon [name]="meta().icon" [size]="small() ? 12 : 13" [stroke]="2.2" />
      {{ label() || meta().label }}
    </span>
  `,
})
export class StatusBadgeComponent {
  readonly status = input.required<string | null | undefined>();
  readonly label = input<string>('');
  readonly small = input<boolean>(false);
  protected readonly meta = computed(() => statusMeta(this.status()));
}
