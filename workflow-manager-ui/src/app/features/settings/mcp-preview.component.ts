import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { CatalogService } from '../../core/catalog.service';
import { McpPreview } from '../../core/models';
import { prettyJson } from '../../core/format';
import { IconComponent } from '../../shared/icon.component';
import { LoadingComponent } from '../../shared/state-views.component';

const FALLBACK = [
  { id: 'opencode', name: 'OpenCode' },
  { id: 'cursor', name: 'Cursor agent CLI' },
  { id: 'claude', name: 'Claude Code' },
];

/** Shows the Jira MCP config the Factory CLI writes for each harness. */
@Component({
  selector: 'app-mcp-preview',
  imports: [IconComponent, LoadingComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card">
      <header class="card-header">
        <h3><app-icon name="plug" [size]="15" /> Jira MCP config</h3>
        <div class="segmented">
          @for (h of harnesses(); track h.id) {
            <button type="button" [class.active]="h.id === harness()" (click)="harness.set(h.id)">{{ h.name }}</button>
          }
        </div>
      </header>
      <div class="card-body">
        <p class="muted intro">
          Generated per harness so every agent can read the Jira story through MCP. This is what the Factory CLI writes into the run workspace.
        </p>
        @if (loading()) {
          <app-loading label="Loading preview…" />
        } @else if (error()) {
          <div class="callout callout-red"><app-icon name="alert" [size]="15" /> {{ error() }}</div>
        } @else if (preview(); as p) {
          <div class="file">
            <span class="mono fname"><app-icon name="file" [size]="13" /> {{ p.file }}</span>
            <button class="btn btn-ghost btn-sm" type="button" (click)="copy()">
              <app-icon [name]="copied() ? 'check' : 'copy'" [size]="14" /> {{ copied() ? 'Copied' : 'Copy' }}
            </button>
          </div>
          <pre class="code-block">{{ content() }}</pre>
        }
      </div>
    </section>
  `,
  styles: `
    .intro {
      margin: 0 0 12px;
      font-size: 13px;
    }
    .file {
      display: flex;
      align-items: center;
      justify-content: space-between;
      padding: 6px 6px 6px 12px;
      border: 1px solid var(--console-border);
      border-bottom: 0;
      border-radius: 10px 10px 0 0;
      background: var(--console-bg-2);
      color: #c3cde0;
    }
    .file .btn {
      color: #c3cde0;
    }
    .file .btn:hover {
      background: #1a2342;
      color: #fff;
    }
    .fname {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      font-size: 12px;
    }
    pre {
      border-radius: 0 0 10px 10px;
      max-height: 360px;
    }
  `,
})
export class McpPreviewComponent {
  private readonly api = inject(ApiService);
  private readonly catalog = inject(CatalogService);

  protected readonly harnesses = computed(() => {
    const list = this.catalog.harnesses();
    return list.length ? list.map((h) => ({ id: h.id, name: h.name })) : FALLBACK;
  });
  protected readonly harness = signal('opencode');
  protected readonly preview = signal<McpPreview | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly copied = signal(false);
  protected readonly content = computed(() => {
    const p = this.preview();
    return p ? prettyJson(p.content) : '';
  });

  constructor() {
    effect(() => {
      const h = this.harness();
      untracked(() => this.load(h));
    });
  }

  private load(harness: string): void {
    this.loading.set(true);
    this.error.set('');
    this.api.mcpPreview(harness).subscribe({
      next: (p) => {
        if (this.harness() !== harness) return;
        this.preview.set(p);
        this.loading.set(false);
      },
      error: (err) => {
        if (this.harness() !== harness) return;
        this.loading.set(false);
        this.error.set(apiErrorMessage(err, 'Could not load the MCP preview'));
      },
    });
  }

  copy(): void {
    navigator.clipboard?.writeText(this.preview()?.content ?? '').then(
      () => {
        this.copied.set(true);
        setTimeout(() => this.copied.set(false), 1500);
      },
      () => {},
    );
  }
}
