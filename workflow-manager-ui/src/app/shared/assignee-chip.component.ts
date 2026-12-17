import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Assignee } from '../core/models';

/** Initials and name of the person a story is assigned to, or "Unassigned". */
@Component({
  selector: 'app-assignee-chip',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (assignee(); as a) {
      <span class="chip" [title]="a.name + ' · ' + a.email + (a.assignedBy === 'auto' ? ' · assigned by the factory' : ' · assigned by ' + a.assignedBy)">
        <span class="av" [style.background]="color()">{{ initials() }}</span>
        @if (!compact()) {
          <span class="nm">{{ a.name }}</span>
        }
      </span>
    } @else {
      <span class="chip none" title="No developer yet">
        <span class="av">?</span>
        @if (!compact()) {
          <span class="nm">Unassigned</span>
        }
      </span>
    }
  `,
  styles: `
    :host {
      display: inline-flex;
      min-width: 0;
    }
    .chip {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      min-width: 0;
      font-size: 12.5px;
      font-weight: 550;
    }
    .av {
      flex: none;
      display: inline-grid;
      place-items: center;
      width: 22px;
      height: 22px;
      border-radius: 50%;
      color: #fff;
      font-size: 10px;
      font-weight: 700;
      letter-spacing: 0.02em;
    }
    .nm {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .none {
      color: var(--faint);
      .av {
        background: #e2e8f0;
        color: #64748b;
      }
    }
  `,
})
export class AssigneeChipComponent {
  readonly assignee = input<Assignee | null | undefined>(null);
  readonly compact = input(false);

  protected readonly initials = computed(() => {
    const parts = (this.assignee()?.name ?? '').trim().split(/\s+/).filter(Boolean);
    return ((parts[0]?.[0] ?? '') + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase() || '?';
  });

  /** A stable colour per person. */
  protected readonly color = computed(() => {
    const email = this.assignee()?.email ?? '';
    let h = 0;
    for (const ch of email) h = (h * 31 + ch.charCodeAt(0)) % 360;
    return `hsl(${h} 55% 45%)`;
  });
}
