import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { PersonaService, humanize, initials } from '../core/persona.service';

/** Colored initials avatar for a persona, optionally followed by its name. */
@Component({
  selector: 'app-persona-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span
      class="avatar"
      [style.background]="color()"
      [style.width.px]="size()"
      [style.height.px]="size()"
      [style.font-size.px]="size() * 0.4"
      [attr.title]="name()"
      >{{ abbr() }}</span
    >
    @if (showName()) {
      <span class="name">{{ name() }}</span>
    }
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }
    .avatar {
      display: inline-grid;
      place-items: center;
      border-radius: 999px;
      color: #fff;
      font-weight: 650;
      letter-spacing: 0.02em;
      flex: none;
      box-shadow: inset 0 0 0 1px rgb(255 255 255 / 0.25);
    }
    .name {
      font-weight: 550;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
  `,
})
export class PersonaBadgeComponent {
  private readonly personas = inject(PersonaService);

  readonly personaId = input.required<string | null | undefined>();
  readonly size = input<number>(24);
  readonly showName = input<boolean>(false);

  private readonly persona = computed(() => this.personas.byId(this.personaId()));
  protected readonly name = computed(() => {
    const id = this.personaId();
    return this.persona()?.name ?? (id ? humanize(id) : 'Unassigned');
  });
  protected readonly color = computed(() => this.persona()?.color ?? '#94a3b8');
  protected readonly abbr = computed(() => initials(this.name()));
}
