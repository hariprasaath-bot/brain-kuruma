import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { IconComponent } from './icon.component';

/** Loading placeholder. */
@Component({
  selector: 'app-loading',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<app-icon name="spinner" [size]="18" /><span>{{ label() }}</span>`,
  styles: `
    :host {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 10px;
      padding: 32px 16px;
      color: var(--muted);
      font-size: 14px;
    }
  `,
})
export class LoadingComponent {
  readonly label = input('Loading…');
}

/** Empty state with icon, title, text and projected actions. */
@Component({
  selector: 'app-empty',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="ico"><app-icon [name]="icon()" [size]="22" /></div>
    <h3>{{ title() }}</h3>
    @if (text()) {
      <p>{{ text() }}</p>
    }
    <ng-content />
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
      padding: 32px 16px;
      color: var(--muted);
    }
    .ico {
      display: grid;
      place-items: center;
      width: 44px;
      height: 44px;
      border-radius: 12px;
      background: var(--surface-2);
      border: 1px solid var(--border);
      color: var(--ink-2);
      margin-bottom: 12px;
    }
    h3 {
      margin: 0 0 4px;
      font-size: 15px;
      color: var(--ink);
    }
    p {
      margin: 0 0 12px;
      font-size: 13.5px;
      max-width: 460px;
    }
  `,
})
export class EmptyComponent {
  readonly icon = input<string>('info');
  readonly title = input.required<string>();
  readonly text = input<string>('');
}

/** Inline error callout with optional retry. */
@Component({
  selector: 'app-error',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="callout callout-red">
      <app-icon name="alert" [size]="16" />
      <span class="msg">{{ message() }}</span>
      @if (retryable()) {
        <button class="btn btn-sm btn-secondary" type="button" (click)="retry.emit()">
          <app-icon name="refresh" [size]="14" /> Retry
        </button>
      }
    </div>
  `,
  styles: `
    .msg { flex: 1; }
  `,
})
export class ErrorComponent {
  readonly message = input.required<string>();
  readonly retryable = input(true);
  readonly retry = output<void>();
}
