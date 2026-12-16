import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, untracked } from '@angular/core';
import { ApiStatusService } from '../../core/api-status.service';
import { CatalogService } from '../../core/catalog.service';
import { PersonaService } from '../../core/persona.service';
import { IconComponent } from '../../shared/icon.component';

/** Global banner shown when the backend does not answer. */
@Component({
  selector: 'app-api-banner',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!status.reachable()) {
      <div class="banner" role="alert">
        <app-icon name="plug" [size]="18" />
        <div class="txt">
          <strong>Workflow Manager API is not reachable on :8080</strong>
          <span>Start the Spring Boot backend (<code>http://localhost:8080</code>) — the UI will reconnect automatically.</span>
        </div>
        <button class="btn btn-sm btn-secondary" type="button" (click)="retry()">
          <app-icon name="refresh" [size]="14" /> Retry
        </button>
      </div>
    }
  `,
  styles: `
    .banner {
      display: flex;
      align-items: center;
      gap: 12px;
      max-width: 1600px;
      margin: 16px auto 0;
      padding: 12px 16px;
      border-radius: var(--radius-lg);
      background: #fffbeb;
      border: 1px solid #fde68a;
      color: #92400e;
      width: calc(100% - 64px);
      animation: slide 0.2s ease-out;
    }
    .txt {
      flex: 1;
      display: flex;
      flex-direction: column;
      font-size: 13px;
    }
    strong {
      color: #78350f;
    }
    code {
      font-size: 12px;
    }
    @keyframes slide {
      from {
        opacity: 0;
        transform: translateY(-6px);
      }
    }
    @media (max-width: 900px) {
      .banner {
        width: calc(100% - 32px);
      }
    }
  `,
})
export class ApiBannerComponent {
  protected readonly status = inject(ApiStatusService);
  private readonly personas = inject(PersonaService);
  private readonly catalog = inject(CatalogService);

  constructor() {
    // While the API is down, probe it every few seconds so the UI recovers by itself.
    let timer: ReturnType<typeof setInterval> | null = null;
    effect(() => {
      const up = this.status.reachable();
      if (!up && !timer) timer = setInterval(() => untracked(() => this.personas.load()), 6000);
      if (up && timer) {
        clearInterval(timer);
        timer = null;
      }
    });
    // Reload reference data whenever the backend (re)appears or the user retries.
    let first = true;
    effect(() => {
      this.status.retryTick();
      if (first) {
        first = false;
        return;
      }
      untracked(() => {
        this.personas.load();
        this.catalog.load();
      });
    });
    inject(DestroyRef).onDestroy(() => timer && clearInterval(timer));
  }

  retry(): void {
    this.status.retry();
  }
}
