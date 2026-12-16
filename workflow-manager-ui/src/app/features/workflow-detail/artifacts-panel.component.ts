import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { CatalogService } from '../../core/catalog.service';
import { fileName, formatBytes, relativeTime } from '../../core/format';
import { ArtifactInfo } from '../../core/models';
import { IconComponent } from '../../shared/icon.component';
import { WorkflowDetailStore } from './workflow-detail.store';

interface Group {
  phase: string;
  title: string;
  files: ArtifactInfo[];
}

/** Artifact tree grouped by phase (lifecycle order). */
@Component({
  selector: 'app-artifacts-panel',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card">
      <header class="card-header">
        <h3><app-icon name="folder" [size]="15" /> Artifacts</h3>
        <span class="muted cnt">{{ store.artifacts().length }}</span>
      </header>
      <div class="tree scroll-thin">
        @for (g of groups(); track g.phase) {
          <div class="grp">
            <button type="button" class="gh" (click)="toggle(g.phase)">
              <app-icon [name]="collapsed().has(g.phase) ? 'chevron-right' : 'chevron-down'" [size]="13" />
              <app-icon name="folder" [size]="14" class="fi" />
              <span class="gt">{{ g.title }}</span>
              <span class="gc">{{ g.files.length }}</span>
            </button>
            @if (!collapsed().has(g.phase)) {
              @for (f of g.files; track f.path) {
                <button
                  type="button"
                  class="file"
                  [class.active]="store.viewer()?.path === f.path"
                  (click)="store.openArtifact(f.path)"
                  [title]="f.path"
                >
                  <app-icon [name]="icon(f.path)" [size]="14" />
                  <span class="fn">{{ fileName(f.path) }}</span>
                  <span class="fm">{{ formatBytes(f.size) }}</span>
                </button>
              }
            }
          </div>
        } @empty {
          <div class="empty">
            @if (store.artifactsLoading()) {
              Loading artifacts…
            } @else {
              No artifacts yet. Each agent run writes its outputs here.
            }
          </div>
        }
      </div>
    </section>
  `,
  styles: `
    .cnt {
      font-size: 12px;
    }
    .tree {
      max-height: 360px;
      overflow: auto;
      padding: 6px;
    }
    .gh,
    .file {
      display: flex;
      align-items: center;
      gap: 6px;
      width: 100%;
      border: 0;
      background: none;
      font: inherit;
      color: inherit;
      text-align: left;
      cursor: pointer;
      border-radius: 6px;
    }
    .gh {
      padding: 6px 8px;
      font-weight: 600;
      font-size: 13px;
      color: var(--ink-2);
    }
    .gh:hover,
    .file:hover {
      background: var(--surface-3);
    }
    .fi {
      color: #a5b4fc;
    }
    .gt {
      flex: 1;
    }
    .gc {
      font-size: 11px;
      color: var(--muted);
      background: var(--surface-3);
      padding: 0 6px;
      border-radius: 999px;
    }
    .file {
      padding: 5px 8px 5px 34px;
      font-size: 12.5px;
      color: var(--ink-2);
    }
    .file app-icon {
      color: var(--muted);
    }
    .file.active {
      background: var(--accent-soft);
      color: var(--accent);
    }
    .file.active app-icon {
      color: var(--accent);
    }
    .fn {
      flex: 1;
      font-family: var(--mono);
      font-size: 12px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .fm {
      font-size: 11px;
      color: var(--faint);
      white-space: nowrap;
    }
    .empty {
      padding: 16px 10px;
      font-size: 13px;
      color: var(--muted);
      text-align: center;
    }
  `,
})
export class ArtifactsPanelComponent {
  protected readonly store = inject(WorkflowDetailStore);
  private readonly catalog = inject(CatalogService);

  protected readonly fileName = fileName;
  protected readonly formatBytes = formatBytes;
  protected readonly relativeTime = relativeTime;
  protected readonly collapsed = signal<Set<string>>(new Set());

  protected readonly groups = computed<Group[]>(() => {
    const order = this.store.phases().map((p) => p.id);
    const map = new Map<string, ArtifactInfo[]>();
    for (const a of this.store.artifacts()) {
      const key = a.phase || a.path.split('/')[0] || 'other';
      if (!map.has(key)) map.set(key, []);
      map.get(key)!.push(a);
    }
    return [...map.entries()]
      .map(([phase, files]) => ({
        phase,
        title: this.store.phases().find((p) => p.id === phase)?.title ?? this.catalog.phase(phase)?.title ?? phase,
        files: files.sort((x, y) => x.path.localeCompare(y.path)),
      }))
      .sort((a, b) => rank(order, a.phase) - rank(order, b.phase));
  });

  toggle(phase: string): void {
    this.collapsed.update((s) => {
      const next = new Set(s);
      if (next.has(phase)) next.delete(phase);
      else next.add(phase);
      return next;
    });
  }

  icon(path: string): string {
    const p = path.toLowerCase();
    if (p.endsWith('.json')) return 'code';
    if (p.endsWith('.md')) return 'file';
    return 'file';
  }
}

function rank(order: string[], id: string): number {
  const i = order.indexOf(id);
  return i < 0 ? 999 : i;
}
