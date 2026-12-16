import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { ApiStatusService } from '../../core/api-status.service';
import { CatalogService } from '../../core/catalog.service';
import { Library } from '../../core/models';
import { PersonaService } from '../../core/persona.service';
import { FileViewerComponent } from '../../shared/file-viewer.component';
import { IconComponent } from '../../shared/icon.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { EmptyComponent, ErrorComponent, LoadingComponent } from '../../shared/state-views.component';

type Tab = 'agents' | 'rules' | 'skills' | 'knowledge' | 'mcp';

interface Chip {
  label: string;
  icon?: string;
  accent?: boolean;
}

interface Item {
  id: string;
  title: string;
  subtitle: string;
  path: string;
  tag: string | null;
  persona: string | null;
  chips: Chip[];
}

const TABS: { id: Tab; label: string; icon: string }[] = [
  { id: 'agents', label: 'Agents', icon: 'sparkle' },
  { id: 'rules', label: 'Rules', icon: 'rule' },
  { id: 'skills', label: 'Skills', icon: 'layers' },
  { id: 'knowledge', label: 'Knowledge', icon: 'book' },
  { id: 'mcp', label: 'MCP', icon: 'plug' },
];

/** The AIDLC pack: agents, rules, skills, knowledge and MCP configs, with view / edit / publish. */
@Component({
  selector: 'app-library-page',
  imports: [FormsModule, IconComponent, PersonaBadgeComponent, FileViewerComponent, LoadingComponent, ErrorComponent, EmptyComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './library-page.component.html',
  styleUrl: './library-page.component.scss',
})
export class LibraryPageComponent {
  private readonly api = inject(ApiService);
  private readonly apiStatus = inject(ApiStatusService);
  private readonly catalog = inject(CatalogService);
  protected readonly personas = inject(PersonaService);

  protected readonly tabs = TABS;
  protected readonly tab = signal<Tab>('agents');
  protected readonly onlyMine = signal(true);
  protected readonly filter = signal('');

  protected readonly library = signal<Library | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal('');

  protected readonly selectedPath = signal<string | null>(null);
  protected readonly content = signal<string | null>(null);
  protected readonly contentLoading = signal(false);
  protected readonly contentError = signal('');

  protected readonly editing = signal(false);
  protected readonly draft = signal('');
  protected readonly publishing = signal(false);
  protected readonly publishMsg = signal<{ ok: boolean; text: string } | null>(null);

  protected readonly counts = computed(() => {
    const l = this.library();
    return {
      agents: l?.agents?.length ?? 0,
      rules: l?.rules?.length ?? 0,
      skills: l?.skills?.length ?? 0,
      knowledge: l?.knowledge?.length ?? 0,
      mcp: l?.mcp?.length ?? 0,
    } as Record<Tab, number>;
  });

  protected readonly items = computed<Item[]>(() => {
    const l = this.library();
    if (!l) return [];
    const q = this.filter().trim().toLowerCase();
    let list: Item[];
    switch (this.tab()) {
      case 'agents':
        list = (l.agents ?? []).map((a) => ({
          id: a.id,
          title: a.name,
          subtitle: a.description,
          path: a.path,
          tag: null,
          persona: a.persona,
          chips: [
            ...(a.phase ? [{ label: this.catalog.phase(a.phase)?.title ?? a.phase, icon: 'workflow' }] : []),
            ...(a.skills ?? []).map((s) => ({ label: s, icon: 'sparkle', accent: true })),
            ...(a.rules ?? []).map((r) => ({ label: r, icon: 'rule' })),
          ],
        }));
        break;
      case 'rules':
        list = (l.rules ?? []).map((r) => ({
          id: r.id,
          title: r.title || r.id,
          subtitle: r.id,
          path: r.path,
          tag: r.applies,
          persona: null,
          chips: (r.globs ?? []).map((g) => ({ label: g, icon: 'file' })),
        }));
        break;
      case 'skills':
        list = (l.skills ?? []).map((s) => ({
          id: s.id,
          title: s.name || s.id,
          subtitle: s.description,
          path: s.path,
          tag: null,
          persona: null,
          chips: [],
        }));
        break;
      case 'knowledge':
        list = (l.knowledge ?? []).map((k) => ({
          id: k.id,
          title: k.title || k.id,
          subtitle: k.path,
          path: k.path,
          tag: null,
          persona: null,
          chips: [],
        }));
        break;
      case 'mcp':
        list = (l.mcp ?? []).map((m) => ({
          id: m.id,
          title: m.id,
          subtitle: m.path,
          path: m.path,
          tag: null,
          persona: null,
          chips: [],
        }));
        break;
    }
    return q ? list.filter((i) => `${i.title} ${i.subtitle} ${i.path}`.toLowerCase().includes(q)) : list;
  });

  protected readonly selected = computed(() => this.items().find((i) => i.path === this.selectedPath()) ?? null);
  protected readonly dirty = computed(() => this.editing() && this.draft() !== (this.content() ?? ''));

  constructor() {
    // Reload when persona / filter toggle changes, or when the API comes back.
    effect(() => {
      this.apiStatus.retryTick();
      const persona = this.onlyMine() ? this.personas.selectedId() : null;
      untracked(() => this.load(persona));
    });
    // Keep a valid selection: first item of the current tab.
    effect(() => {
      const items = this.items();
      const current = untracked(() => this.selectedPath());
      if (!items.length) return;
      if (!current || !items.some((i) => i.path === current)) untracked(() => this.open(items[0].path));
    });
  }

  load(persona: string | null): void {
    this.loading.set(true);
    this.error.set('');
    this.api.library(persona).subscribe({
      next: (lib) => {
        this.library.set(lib);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        this.error.set(apiErrorMessage(err, 'Could not load the library'));
      },
    });
  }

  reload(): void {
    this.load(this.onlyMine() ? this.personas.selectedId() : null);
  }

  setTab(t: Tab): void {
    if (this.dirty() && !confirm('Discard unpublished changes?')) return;
    this.tab.set(t);
  }

  open(path: string): void {
    if (path === this.selectedPath() && this.content() !== null) return;
    if (this.dirty() && !confirm('Discard unpublished changes?')) return;
    this.selectedPath.set(path);
    this.editing.set(false);
    this.publishMsg.set(null);
    this.content.set(null);
    this.contentError.set('');
    this.contentLoading.set(true);
    this.api.libraryFile(path).subscribe({
      next: (f) => {
        if (this.selectedPath() !== path) return;
        this.content.set(f.content ?? '');
        this.contentLoading.set(false);
      },
      error: (err) => {
        if (this.selectedPath() !== path) return;
        this.contentLoading.set(false);
        this.contentError.set(apiErrorMessage(err, 'Could not load the file'));
      },
    });
  }

  startEdit(): void {
    this.draft.set(this.content() ?? '');
    this.publishMsg.set(null);
    this.editing.set(true);
  }

  cancelEdit(): void {
    this.editing.set(false);
  }

  publish(): void {
    const path = this.selectedPath();
    if (!path || this.publishing()) return;
    this.publishing.set(true);
    this.publishMsg.set(null);
    this.api.publishLibraryFile({ path, content: this.draft() }).subscribe({
      next: (f) => {
        this.publishing.set(false);
        this.content.set(f.content ?? this.draft());
        this.editing.set(false);
        this.publishMsg.set({ ok: true, text: 'Published. New agent runs will use this version.' });
      },
      error: (err) => {
        this.publishing.set(false);
        this.publishMsg.set({ ok: false, text: apiErrorMessage(err, 'Publish failed') });
      },
    });
  }

  appliesClass(tag: string): string {
    return tag === 'always' ? 'tag-green' : tag === 'globs' ? 'tag-accent' : 'tag-amber';
  }
}
