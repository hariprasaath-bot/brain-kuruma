import { ChangeDetectionStrategy, Component, ElementRef, HostListener, inject, signal } from '@angular/core';
import { PersonaService } from '../../core/persona.service';
import { IconComponent } from '../../shared/icon.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';

/** Top-right persona dropdown. The selection is global state (PersonaService), persisted in localStorage. */
@Component({
  selector: 'app-persona-picker',
  imports: [IconComponent, PersonaBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button class="trigger" type="button" (click)="open.set(!open())" [attr.aria-expanded]="open()">
      <app-persona-badge [personaId]="personas.selected().id" [size]="26" />
      <span class="who">
        <span class="nm">{{ personas.selected().name }}</span>
        <span class="ds">{{ personas.selected().description }}</span>
      </span>
      <app-icon name="chevron-down" [size]="16" />
    </button>

    @if (open()) {
      <div class="menu" role="listbox">
        <div class="menu-head eyebrow">Switch persona</div>
        @for (p of personas.personas(); track p.id) {
          <button
            type="button"
            class="item"
            role="option"
            [class.selected]="p.id === personas.selectedId()"
            [attr.aria-selected]="p.id === personas.selectedId()"
            (click)="choose(p.id)"
          >
            <app-persona-badge [personaId]="p.id" [size]="30" />
            <span class="txt">
              <span class="nm">{{ p.name }}</span>
              <span class="ds">{{ p.description }}</span>
            </span>
            @if (p.id === personas.selectedId()) {
              <app-icon name="check" [size]="16" class="ck" />
            }
          </button>
        }
        @if (!personas.loaded()) {
          <div class="offline">Offline list — API not reachable</div>
        }
      </div>
    }
  `,
  styles: `
    :host {
      position: relative;
      display: block;
    }
    .trigger {
      display: flex;
      align-items: center;
      gap: 10px;
      height: 42px;
      padding: 0 10px 0 6px;
      border: 1px solid var(--border);
      border-radius: 10px;
      background: var(--surface);
      font: inherit;
      color: var(--ink);
      cursor: pointer;
      text-align: left;
      max-width: 320px;
      transition: border-color 0.15s, box-shadow 0.15s;
    }
    .trigger:hover {
      border-color: var(--border-strong);
      box-shadow: var(--shadow-sm);
    }
    .who {
      display: flex;
      flex-direction: column;
      min-width: 0;
      line-height: 1.2;
    }
    .nm {
      font-weight: 600;
      font-size: 13px;
    }
    .ds {
      font-size: 11.5px;
      color: var(--muted);
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
      max-width: 210px;
    }
    .menu {
      position: absolute;
      right: 0;
      top: calc(100% + 6px);
      width: 340px;
      padding: 6px;
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 12px;
      box-shadow: var(--shadow-lg);
      animation: drop 0.14s ease-out;
    }
    .menu-head {
      padding: 8px 10px 6px;
    }
    .item {
      display: flex;
      align-items: center;
      gap: 12px;
      width: 100%;
      padding: 8px 10px;
      border: 0;
      border-radius: 8px;
      background: none;
      font: inherit;
      color: inherit;
      text-align: left;
      cursor: pointer;
    }
    .item:hover {
      background: var(--surface-3);
    }
    .item.selected {
      background: var(--accent-soft);
    }
    .txt {
      display: flex;
      flex-direction: column;
      flex: 1;
      min-width: 0;
      line-height: 1.3;
    }
    .txt .ds {
      white-space: normal;
      max-width: none;
    }
    .ck {
      color: var(--accent);
    }
    .offline {
      padding: 6px 10px;
      font-size: 11.5px;
      color: var(--amber);
    }
    @keyframes drop {
      from {
        opacity: 0;
        transform: translateY(-4px);
      }
    }
    @media (max-width: 900px) {
      .who .ds {
        display: none;
      }
    }
  `,
})
export class PersonaPickerComponent {
  protected readonly personas = inject(PersonaService);
  private readonly host = inject(ElementRef<HTMLElement>);
  protected readonly open = signal(false);

  choose(id: string): void {
    this.personas.select(id);
    this.open.set(false);
  }

  @HostListener('document:click', ['$event'])
  onDocumentClick(e: MouseEvent): void {
    if (this.open() && !(this.host.nativeElement as HTMLElement).contains(e.target as Node)) this.open.set(false);
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    this.open.set(false);
  }
}
