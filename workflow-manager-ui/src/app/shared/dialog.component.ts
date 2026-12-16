import { ChangeDetectionStrategy, Component, ElementRef, HostListener, afterNextRender, inject, input, output } from '@angular/core';
import { IconComponent } from './icon.component';

/** Minimal modal dialog: backdrop + panel with header, projected body and `[dialog-footer]` slot. */
@Component({
  selector: 'app-dialog',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="backdrop" (click)="closed.emit()"></div>
    <section class="panel size-{{ size() }}" role="dialog" aria-modal="true" [attr.aria-label]="title()">
      <header>
        <div class="titles">
          <h2>{{ title() }}</h2>
          @if (subtitle()) {
            <p class="muted">{{ subtitle() }}</p>
          }
        </div>
        <button class="btn btn-ghost btn-icon" type="button" (click)="closed.emit()" aria-label="Close">
          <app-icon name="x" [size]="18" />
        </button>
      </header>
      <div class="body"><ng-content /></div>
      <footer><ng-content select="[dialog-footer]" /></footer>
    </section>
  `,
  styles: `
    :host {
      position: fixed;
      inset: 0;
      z-index: 100;
      display: grid;
      place-items: center;
      padding: 24px;
    }
    .backdrop {
      position: absolute;
      inset: 0;
      background: rgb(15 23 42 / 0.42);
      backdrop-filter: blur(2px);
      animation: fade 0.15s ease-out;
    }
    .panel {
      position: relative;
      width: 100%;
      max-height: calc(100vh - 48px);
      display: flex;
      flex-direction: column;
      background: var(--surface);
      border-radius: var(--radius-lg);
      border: 1px solid var(--border);
      box-shadow: var(--shadow-lg);
      animation: pop 0.18s ease-out;
    }
    .size-sm { max-width: 440px; }
    .size-md { max-width: 620px; }
    .size-lg { max-width: 920px; }
    .size-xl { max-width: 1180px; height: calc(100vh - 48px); }
    header {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 16px;
      padding: 20px 24px 12px;
    }
    h2 {
      margin: 0;
      font-size: 17px;
    }
    .titles p {
      margin: 4px 0 0;
      font-size: 13px;
      word-break: break-all;
    }
    .body {
      padding: 8px 24px 16px;
      overflow: auto;
      flex: 1;
    }
    footer {
      display: flex;
      justify-content: flex-end;
      gap: 8px;
      padding: 0 24px;
    }
    footer:not(:empty) {
      padding: 14px 24px;
      border-top: 1px solid var(--border);
    }
    @keyframes fade { from { opacity: 0; } }
    @keyframes pop { from { opacity: 0; transform: translateY(8px) scale(0.985); } }
  `,
})
export class DialogComponent {
  readonly title = input<string>('');
  readonly subtitle = input<string>('');
  readonly size = input<'sm' | 'md' | 'lg' | 'xl'>('md');
  readonly closed = output<void>();

  constructor() {
    // `autofocus` is ignored for dynamically inserted content: focus it explicitly.
    const host = inject(ElementRef<HTMLElement>);
    afterNextRender(() => (host.nativeElement as HTMLElement).querySelector<HTMLElement>('[autofocus]')?.focus());
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    this.closed.emit();
  }
}
