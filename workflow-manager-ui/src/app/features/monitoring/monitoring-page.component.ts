import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { AppHealth, Incident, MonitoredApp, MonitoringOverview } from '../../core/models';
import { PersonaService } from '../../core/persona.service';
import { IconComponent } from '../../shared/icon.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { ErrorComponent, LoadingComponent } from '../../shared/state-views.component';
import { IncidentDialogComponent } from './incident-dialog.component';
import { MetricChartComponent } from './metric-chart.component';

type Tab = 'metrics' | 'codes' | 'logs';

const FAULT_LABEL: Record<string, string> = {
  'http-5xx': 'Spike of 5xx errors',
  memory: 'Memory leak',
  cpu: 'High CPU',
  latency: 'Slow responses',
  health: 'Outage (health check fails)',
};

const CODE_TEXT: Record<number, string> = {
  200: 'OK', 201: 'Created', 204: 'No content', 304: 'Not modified', 400: 'Bad request', 404: 'Not found',
  409: 'Conflict', 500: 'Internal server error', 502: 'Bad gateway', 503: 'Service unavailable', 504: 'Gateway timeout',
};

/**
 * Applications from knowledge/repos.yaml with their health, traffic and resources, and the
 * monitoring agent that opens and triages incidents. Telemetry is simulated in this POC.
 */
@Component({
  selector: 'app-monitoring-page',
  imports: [FormsModule, IconComponent, PersonaBadgeComponent, LoadingComponent, ErrorComponent, MetricChartComponent, IncidentDialogComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './monitoring-page.component.html',
  styleUrl: './monitoring-page.component.scss',
})
export class MonitoringPageComponent {
  private readonly api = inject(ApiService);
  private readonly personas = inject(PersonaService);

  protected readonly data = signal<MonitoringOverview | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly selectedName = signal<string | null>(null);
  protected readonly detail = signal<MonitoredApp | null>(null);
  protected readonly tab = signal<Tab>('metrics');
  protected readonly openIncidentId = signal<string | null>(null);
  protected readonly faultBusy = signal(false);
  protected readonly faultError = signal<string | null>(null);
  protected readonly now = signal(Date.now());
  protected faultChoice = 'http-5xx';

  private readonly logBox = viewChild<ElementRef<HTMLElement>>('logBox');

  protected readonly faultLabel = FAULT_LABEL;

  protected readonly apps = computed(() => this.data()?.apps ?? []);
  protected readonly selected = computed<MonitoredApp | null>(() => {
    const name = this.selectedName();
    const fromList = this.apps().find((a) => a.name === name) ?? this.apps()[0] ?? null;
    const d = this.detail();
    return d && fromList && d.name === fromList.name ? { ...fromList, codes: d.codes, logs: d.logs } : fromList;
  });
  protected readonly incidents = computed(() => this.data()?.incidents ?? []);
  protected readonly openIncident = computed(() => this.incidents().find((i) => i.id === this.openIncidentId()) ?? null);
  protected readonly needsDecision = computed(() => this.incidents().filter((i) => i.status === 'awaiting_decision').length);
  protected readonly rules = computed(() => this.data()?.agent.rules ?? []);

  protected readonly codeRows = computed(() => {
    const codes = this.selected()?.codes ?? [];
    const total = codes.reduce((s, c) => s + c.count, 0) || 1;
    return codes.map((c) => ({ ...c, text: CODE_TEXT[c.code] ?? '', share: (100 * c.count) / total }));
  });
  protected readonly classBars = computed(() => {
    const s = this.selected()?.series;
    if (!s) return [];
    const sum = (a: number[]) => a.reduce((x, y) => x + y, 0);
    const parts = [
      { cls: '2xx', label: '2xx success', count: sum(s.c2xx), color: '#0aac23' },
      { cls: '3xx', label: '3xx redirect', count: sum(s.c3xx), color: '#94a3b8' },
      { cls: '4xx', label: '4xx client error', count: sum(s.c4xx), color: '#fbb315' },
      { cls: '5xx', label: '5xx server error', count: sum(s.c5xx), color: '#dc3c3d' },
    ];
    const total = parts.reduce((x, p) => x + p.count, 0) || 1;
    return parts.map((p) => ({ ...p, share: (100 * p.count) / total }));
  });

  constructor() {
    const destroyRef = inject(DestroyRef);
    this.refresh();
    const timer = setInterval(() => {
      this.now.set(Date.now());
      this.refresh();
    }, 2500);
    destroyRef.onDestroy(() => clearInterval(timer));

    effect(() => {
      // keep the log tail at the bottom as lines arrive
      const box = this.logBox()?.nativeElement;
      this.selected()?.logs?.length;
      if (box && this.tab() === 'logs') {
        queueMicrotask(() => (box.scrollTop = box.scrollHeight));
      }
    });
  }

  protected refresh(): void {
    this.api.monitoring().subscribe({
      next: (d) => {
        this.data.set(d);
        this.loadError.set(null);
        const name = this.selectedName() ?? d.apps[0]?.name;
        if (name) {
          if (!this.selectedName()) this.selectedName.set(name);
          this.api.monitoredApp(name).subscribe({ next: (a) => this.detail.set(a), error: () => {} });
        }
      },
      error: (err) => this.loadError.set(apiErrorMessage(err, 'Cannot load monitoring')),
    });
  }

  protected select(name: string): void {
    this.selectedName.set(name);
    this.detail.set(null);
    this.api.monitoredApp(name).subscribe({ next: (a) => this.detail.set(a), error: () => {} });
  }

  protected simulate(app: MonitoredApp, fault: string | null): void {
    this.faultBusy.set(true);
    this.faultError.set(null);
    this.api.simulateFault(app.name, fault, this.personas.selectedId()).subscribe({
      next: () => {
        this.faultBusy.set(false);
        this.refresh();
      },
      error: (err) => {
        this.faultBusy.set(false);
        this.faultError.set(apiErrorMessage(err, 'Cannot change the simulation'));
      },
    });
  }

  protected incidentChanged(inc: Incident): void {
    const d = this.data();
    if (d) this.data.set({ ...d, incidents: d.incidents.map((i) => (i.id === inc.id ? inc : i)) });
    this.refresh();
  }

  // ---- formatting ----

  protected healthTone(h: AppHealth): string {
    return h === 'UP' ? 'tone-green' : h === 'DEGRADED' ? 'tone-amber' : 'tone-red';
  }

  protected healthIcon(h: AppHealth): string {
    return h === 'UP' ? 'check' : h === 'DEGRADED' ? 'alert' : 'x';
  }

  protected healthText(h: AppHealth): string {
    return h === 'UP' ? 'Healthy' : h === 'DEGRADED' ? 'Degraded' : 'Down';
  }

  protected ago(iso: string | null | undefined): string {
    if (!iso) return 'not yet';
    const s = Math.max(0, Math.round((this.now() - new Date(iso).getTime()) / 1000));
    if (s < 60) return `${s} s ago`;
    if (s < 3600) return `${Math.round(s / 60)} min ago`;
    return `${Math.round(s / 3600)} h ago`;
  }

  protected clock(t: number | string): string {
    return new Date(t).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  }

  protected ruleText(r: { metric: string; above: number; unit: string; title: string }): string {
    const names: Record<string, string> = { errorRate: '5xx rate', memoryPct: 'Memory', cpuPct: 'CPU', p95Ms: 'p95 latency', down: 'Health check' };
    if (r.metric === 'down') return 'Health check fails';
    const v = r.unit === 'ms' ? `${(r.above / 1000).toFixed(1)} s` : `${r.above}${r.unit}`;
    return `${names[r.metric] ?? r.metric} > ${v}`;
  }

  protected latency(ms: number): string {
    return ms >= 1000 ? `${(ms / 1000).toFixed(1)} s` : `${Math.round(ms)} ms`;
  }

  protected spark(values: number[], w = 120, h = 28): string {
    if (values.length < 2) return '';
    const max = Math.max(...values) * 1.1 || 1;
    const min = Math.min(...values) * 0.9;
    return values
      .map((v, i) => `${i ? 'L' : 'M'}${((i / (values.length - 1)) * w).toFixed(1)},${(h - ((v - min) / (max - min || 1)) * h).toFixed(1)}`)
      .join('');
  }

  protected sevTone(s: string): string {
    return s === 'critical' ? 'tone-red' : s === 'serious' ? 'tone-orange' : 'tone-amber';
  }

  protected statusTone(s: string): string {
    return ({ triaging: 'tone-accent', awaiting_decision: 'tone-amber', story_created: 'tone-green', dismissed: 'tone-slate' } as Record<string, string>)[s] ?? 'tone-slate';
  }

  protected statusLabel(s: string): string {
    return ({ triaging: 'Triaging', awaiting_decision: 'Needs a decision', story_created: 'Story created', dismissed: 'Dismissed' } as Record<string, string>)[s] ?? s;
  }

  protected eventIcon(kind: string): string {
    return ({ incident: 'alert', triage: 'sparkle', recovered: 'check', story: 'jira', info: 'info' } as Record<string, string>)[kind] ?? 'dot';
  }
}
