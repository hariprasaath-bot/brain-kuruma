import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Subscription } from 'rxjs';
import { marked } from 'marked';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { CatalogService } from '../../core/catalog.service';
import { compactNumber, fileName, formatClock, formatTime } from '../../core/format';
import { LogLevel, Run, RunEvent, RunMetrics, RunStatus, ToolStatus } from '../../core/models';
import { SseService, StreamState } from '../../core/sse.service';
import { IconComponent } from '../../shared/icon.component';
import { StatusBadgeComponent } from '../../shared/status-badge.component';
import { WorkflowDetailStore } from './workflow-detail.store';

type Entry =
  | { id: number; kind: 'banner'; tone: 'start' | 'succeeded' | 'failed' | 'cancelled'; text: string; ts: string }
  | { id: number; kind: 'step'; text: string; ts: string }
  | { id: number; kind: 'text'; text: string; ts: string }
  | { id: number; kind: 'thinking'; text: string; ts: string }
  | { id: number; kind: 'tool'; tool: string; detail: string; status: ToolStatus; ts: string }
  | { id: number; kind: 'log'; level: LogLevel; text: string; ts: string }
  | { id: number; kind: 'artifact'; path: string; ts: string }
  | { id: number; kind: 'raw'; text: string; ts: string };

/** Omit that distributes over the union members. */
type NewEntry = Entry extends infer E ? (E extends Entry ? Omit<E, 'id'> : never) : never;

const EMPTY_METRICS: RunMetrics = { turns: 0, toolCalls: 0, inputTokens: 0, outputTokens: 0, cost: 0, failures: 0 };

/** Terminal-like live view of a run's SSE stream (also used to replay past runs). */
@Component({
  selector: 'app-run-console',
  imports: [IconComponent, StatusBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './run-console.component.html',
  styleUrl: './run-console.component.scss',
})
export class RunConsoleComponent {
  private readonly api = inject(ApiService);
  private readonly sse = inject(SseService);
  protected readonly catalog = inject(CatalogService);
  protected readonly store = inject(WorkflowDetailStore);

  readonly runId = input<string | null>(null);
  readonly finished = output<RunStatus>();

  private readonly scroller = viewChild<ElementRef<HTMLElement>>('scroller');

  protected readonly run = signal<Run | null>(null);
  protected readonly runError = signal('');
  protected readonly entries = signal<Entry[]>([]);
  protected readonly metrics = signal<RunMetrics>(EMPTY_METRICS);
  protected readonly status = signal<RunStatus | null>(null);
  protected readonly stream = signal<StreamState>('closed');
  protected readonly startedAt = signal<number | null>(null);
  protected readonly finishedAt = signal<number | null>(null);
  protected readonly autoScroll = signal(true);
  protected readonly cancelling = signal(false);
  protected readonly cancelError = signal('');
  protected readonly now = signal(Date.now());
  /** True if this console saw the run live (vs. replaying a finished one). */
  protected readonly live = signal(false);

  protected readonly fileName = fileName;
  protected readonly formatTime = formatTime;
  protected readonly firstLine = (text: string): string => {
    const line = (text ?? '').trim().split('\n')[0].replace(/[*_#`]/g, '');
    return line.length > 110 ? `${line.slice(0, 110)}…` : line;
  };
  protected readonly compact = compactNumber;

  private nextId = 0;
  private sub: Subscription | null = null;

  protected readonly isRunning = computed(() => this.status() === 'running');

  protected readonly elapsed = computed(() => {
    const start = this.startedAt();
    if (!start) return '00:00';
    const end = this.finishedAt() ?? (this.isRunning() ? this.now() : null);
    if (end) return formatClock(end - start);
    return formatClock(this.run()?.durationMs ?? 0);
  });

  protected readonly lastStepId = computed(() => {
    const list = this.entries();
    for (let i = list.length - 1; i >= 0; i--) if (list[i].kind === 'step') return list[i].id;
    return -1;
  });

  protected readonly harnessName = computed(() => {
    const h = this.run()?.harness;
    return h ? this.catalog.harnessName(h) : '—';
  });

  protected readonly agentName = computed(() => {
    const a = this.run()?.agent;
    return a ? this.catalog.agentName(a) : '';
  });

  constructor() {
    // (Re)connect whenever the selected run changes.
    effect((onCleanup) => {
      const id = this.runId();
      untracked(() => this.connect(id));
      onCleanup(() => this.disconnect());
    });

    // Auto-scroll to the newest line.
    effect(() => {
      this.entries();
      if (!this.autoScroll()) return;
      const el = this.scroller()?.nativeElement;
      if (el) requestAnimationFrame(() => (el.scrollTop = el.scrollHeight));
    });

    const tick = setInterval(() => {
      if (this.isRunning()) this.now.set(Date.now());
    }, 1000);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(tick);
      this.disconnect();
    });
  }

  private connect(id: string | null): void {
    this.disconnect();
    this.entries.set([]);
    this.metrics.set(EMPTY_METRICS);
    this.status.set(null);
    this.run.set(null);
    this.runError.set('');
    this.startedAt.set(null);
    this.finishedAt.set(null);
    this.cancelError.set('');
    this.cancelling.set(false);
    this.live.set(false);
    if (!id) return;

    this.api.run(id).subscribe({
      next: (run) => {
        if (this.runId() !== id) return;
        this.run.set(run);
        if (!this.status() || this.status() === 'running') this.status.set(run.status);
        if (run.status === 'running') this.live.set(true);
        if (!this.startedAt() && run.startedAt) this.startedAt.set(Date.parse(run.startedAt));
        if (run.finishedAt) this.finishedAt.set(Date.parse(run.finishedAt));
        if (isEmpty(this.metrics()) && run.metrics) this.metrics.set(run.metrics);
      },
      error: (err) => this.runError.set(apiErrorMessage(err, 'Could not load run')),
    });

    this.sub = this.sse.runEvents(id).subscribe((msg) => {
      if (msg.kind === 'state' && msg.state) this.stream.set(msg.state);
      if (msg.kind === 'event' && msg.event) this.apply(msg.event);
    });
  }

  private disconnect(): void {
    this.sub?.unsubscribe();
    this.sub = null;
    this.stream.set('closed');
  }

  private push(entry: NewEntry): void {
    this.entries.update((list) => [...list, { ...entry, id: this.nextId++ } as Entry]);
  }

  private apply(e: RunEvent): void {
    const ts = e.ts ?? new Date().toISOString();
    switch (e.type) {
      case 'run.started':
        if (e.ts) this.startedAt.set(Date.parse(e.ts));
        if (!this.status()) this.status.set('running');
        this.push({ kind: 'banner', tone: 'start', text: e.message || 'Run started', ts });
        break;
      case 'run.finished': {
        const status = (e.status as RunStatus) || 'succeeded';
        this.status.set(status);
        if (e.ts) this.finishedAt.set(Date.parse(e.ts));
        if (e.metrics) this.metrics.set(e.metrics);
        const label = status === 'succeeded' ? 'Run succeeded' : status === 'cancelled' ? 'Run cancelled' : 'Run failed';
        this.push({ kind: 'banner', tone: status as 'succeeded' | 'failed' | 'cancelled', text: e.message ? `${label} — ${e.message}` : label, ts });
        const known = this.store.runs().find((r) => r.id === this.runId());
        if (this.live() || known?.status === 'running') {
          this.finished.emit(status);
          this.store.onRunFinished();
        }
        break;
      }
      case 'step':
        this.push({ kind: 'step', text: e.message ?? '', ts });
        break;
      case 'text': {
        const chunk = e.text ?? e.message ?? '';
        this.entries.update((list) => {
          const last = list[list.length - 1];
          if (last && last.kind === 'text') return [...list.slice(0, -1), { ...last, text: last.text + chunk }];
          return [...list, { id: this.nextId++, kind: 'text', text: chunk, ts }];
        });
        break;
      }
      case 'thinking': {
        const chunk = e.text ?? e.message ?? '';
        this.entries.update((list) => {
          const last = list[list.length - 1];
          if (last && last.kind === 'thinking') return [...list.slice(0, -1), { ...last, text: `${last.text}\n\n${chunk}` }];
          return [...list, { id: this.nextId++, kind: 'thinking', text: chunk, ts }];
        });
        break;
      }
      case 'tool':
        this.applyTool(e, ts);
        break;
      case 'usage':
        if (e.metrics) this.metrics.set(e.metrics);
        break;
      case 'artifact':
        if (e.path) this.push({ kind: 'artifact', path: e.path, ts });
        break;
      case 'log':
        this.push({ kind: 'log', level: e.level ?? 'info', text: e.message ?? '', ts });
        break;
      default:
        this.push({ kind: 'raw', text: e.message ?? e.text ?? JSON.stringify(e), ts });
    }
  }

  /** `started` adds a row; `completed` / `failed` updates the matching open row. */
  private applyTool(e: RunEvent, ts: string): void {
    const status = (e.status as ToolStatus) || 'completed';
    const tool = e.tool ?? 'tool';
    const detail = e.detail ?? '';
    if (status !== 'started') {
      const list = this.entries();
      for (let i = list.length - 1; i >= 0; i--) {
        const it = list[i];
        if (it.kind === 'tool' && it.status === 'started' && it.tool === tool && (!detail || !it.detail || it.detail === detail)) {
          const updated = { ...it, status, detail: it.detail || detail };
          this.entries.set([...list.slice(0, i), updated, ...list.slice(i + 1)]);
          return;
        }
      }
    }
    this.push({ kind: 'tool', tool, detail, status, ts });
  }

  toggleScroll(): void {
    this.autoScroll.update((v) => !v);
  }

  cancel(): void {
    const id = this.runId();
    if (!id || this.cancelling()) return;
    this.cancelling.set(true);
    this.cancelError.set('');
    this.api.cancelRun(id).subscribe({
      next: (run) => {
        this.cancelling.set(false);
        this.run.set(run);
        if (run.status !== 'running') {
          this.status.set(run.status);
          this.store.onRunFinished();
        }
      },
      error: (err) => {
        this.cancelling.set(false);
        this.cancelError.set(apiErrorMessage(err, 'Cancel failed'));
      },
    });
  }

  reconnect(): void {
    this.connect(this.runId());
  }

  private readonly proseCache = new Map<string, string>();

  /** Agent text is markdown (bold, code, lists); render it, sanitised by Angular's [innerHTML]. */
  protected prose(text: string): string {
    let html = this.proseCache.get(text);
    if (html === undefined) {
      try {
        html = marked.parse(text, { async: false, gfm: true, breaks: true }) as string;
      } catch {
        html = text.replace(/&/g, '&amp;').replace(/</g, '&lt;');
      }
      if (this.proseCache.size > 500) this.proseCache.clear();
      this.proseCache.set(text, html);
    }
    return html;
  }
}

function isEmpty(m: RunMetrics): boolean {
  return !m.turns && !m.toolCalls && !m.inputTokens && !m.outputTokens && !m.failures;
}
