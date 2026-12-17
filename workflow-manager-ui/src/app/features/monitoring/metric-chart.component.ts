import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, afterNextRender, computed, inject, input, signal } from '@angular/core';

/**
 * One metric over time: a 2 px line with a light area, an optional dashed alert threshold, and a
 * crosshair with a tooltip on hover. Single series, so no legend: the title names it.
 */
@Component({
  selector: 'app-metric-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="head">
      <span class="title">{{ title() }}</span>
      <span class="now" [class.over]="over()">{{ format(last()) }}</span>
    </div>
    <div class="plot" (pointermove)="move($event)" (pointerleave)="hover.set(null)">
      @if (w() > 0) {
        <svg [attr.width]="w()" [attr.height]="height()" role="img" [attr.aria-label]="title() + ', now ' + format(last())">
          @for (g of grid(); track g.v) {
            <line class="grid" [attr.x1]="padL" [attr.x2]="w()" [attr.y1]="g.y" [attr.y2]="g.y" />
            <text class="axis" [attr.x]="padL - 6" [attr.y]="g.y + 3.5" text-anchor="end">{{ format(g.v, true) }}</text>
          }
          <path class="area" [attr.d]="area()" />
          <path class="line" [attr.d]="line()" />
          @if (thresholdY(); as ty) {
            <line class="threshold" [attr.x1]="padL" [attr.x2]="w()" [attr.y1]="ty" [attr.y2]="ty" />
            <text class="threshold-label" [attr.x]="w() - 4" [attr.y]="ty - 4" text-anchor="end">Alert above {{ format(threshold()!, true) }}</text>
          }
          <text class="axis" [attr.x]="padL" [attr.y]="height() - 2">{{ span() }}</text>
          <text class="axis" [attr.x]="w()" [attr.y]="height() - 2" text-anchor="end">now</text>
          @if (hover(); as h) {
            <line class="cross" [attr.x1]="h.x" [attr.x2]="h.x" y1="0" [attr.y2]="plotH()" />
            <circle class="dot" [attr.cx]="h.x" [attr.cy]="h.y" r="4" />
          }
        </svg>
        @if (hover(); as h) {
          <div class="tip" [style.left.px]="h.x" [class.flip]="h.x > w() - 120">
            <strong>{{ format(h.v) }}</strong>
            <span>{{ h.time }}</span>
          </div>
        }
      }
    </div>
  `,
  styles: `
    :host { display: block; min-width: 0; }
    .head { display: flex; align-items: baseline; justify-content: space-between; gap: 8px; margin-bottom: 6px; }
    .title { font-size: 12.5px; font-weight: 600; color: var(--ink-2); }
    .now { font-size: 15px; font-weight: 700; color: var(--ink); font-variant-numeric: tabular-nums; }
    .now.over { color: #b91c1c; }
    .plot { position: relative; }
    svg { display: block; overflow: visible; }
    .grid { stroke: var(--border); stroke-width: 1; }
    .axis { fill: var(--faint); font-size: 10.5px; font-variant-numeric: tabular-nums; }
    .line { fill: none; stroke: #257de0; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round; }
    .area { fill: #257de0; opacity: 0.08; }
    .threshold { stroke: #dc3c3d; stroke-width: 1.5; stroke-dasharray: 5 4; }
    .threshold-label { fill: #b91c1c; font-size: 10.5px; font-weight: 600; }
    .cross { stroke: var(--ink-2); stroke-width: 1; opacity: 0.35; }
    .dot { fill: #257de0; stroke: var(--surface); stroke-width: 2; }
    .tip {
      position: absolute; top: -6px; transform: translateX(10px); pointer-events: none;
      background: var(--ink); color: #fff; border-radius: 6px; padding: 5px 8px;
      display: flex; flex-direction: column; gap: 1px; white-space: nowrap; box-shadow: var(--shadow);
      strong { font-size: 13px; font-variant-numeric: tabular-nums; }
      span { font-size: 11px; opacity: 0.75; }
    }
    .tip.flip { transform: translateX(calc(-100% - 10px)); }
  `,
})
export class MetricChartComponent {
  readonly title = input.required<string>();
  readonly values = input.required<number[]>();
  readonly times = input.required<number[]>();
  readonly unit = input<string>('');
  readonly threshold = input<number | null>(null);
  /** Fixed top of the scale (100 for percentages); otherwise it fits the data and the threshold. */
  readonly max = input<number | null>(null);
  readonly height = input<number>(132);

  readonly padL = 40;
  private readonly el = inject(ElementRef<HTMLElement>);
  protected readonly w = signal(0);
  protected readonly hover = signal<{ x: number; y: number; v: number; time: string } | null>(null);

  protected readonly plotH = computed(() => this.height() - 16);
  protected readonly last = computed(() => this.values().at(-1) ?? 0);
  protected readonly over = computed(() => this.threshold() !== null && this.last() > this.threshold()!);

  private readonly top = computed(() => {
    if (this.max() !== null) return this.max()!;
    const peak = Math.max(...this.values(), this.threshold() ?? 0, 1);
    const step = Math.pow(10, Math.floor(Math.log10(peak)));
    return Math.ceil((peak * 1.15) / step) * step;
  });

  protected readonly grid = computed(() => [0, 0.5, 1].map((f) => ({ v: this.top() * f, y: this.y(this.top() * f) })));
  protected readonly thresholdY = computed(() => {
    const t = this.threshold();
    return t === null || t > this.top() ? null : this.y(t);
  });

  protected readonly line = computed(() => this.points().map((p, i) => `${i ? 'L' : 'M'}${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(''));
  protected readonly area = computed(() => {
    const pts = this.points();
    if (!pts.length) return '';
    return `${this.line()}L${pts.at(-1)![0].toFixed(1)},${this.plotH()}L${pts[0][0].toFixed(1)},${this.plotH()}Z`;
  });
  protected readonly span = computed(() => {
    const t = this.times();
    if (t.length < 2) return '';
    const min = Math.round((t.at(-1)! - t[0]) / 60000);
    return `${min} min ago`;
  });

  private readonly points = computed(() => {
    const v = this.values();
    const n = v.length;
    return v.map((value, i) => [this.x(i, n), this.y(value)] as [number, number]);
  });

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const ro = new ResizeObserver(([entry]) => this.w.set(Math.floor(entry.contentRect.width)));
      ro.observe(this.el.nativeElement);
      destroyRef.onDestroy(() => ro.disconnect());
    });
  }

  private x(i: number, n: number): number {
    return this.padL + (n <= 1 ? 0 : (i / (n - 1)) * (this.w() - this.padL));
  }

  private y(v: number): number {
    const h = this.plotH();
    return h - (Math.min(v, this.top()) / this.top()) * (h - 4);
  }

  protected move(event: PointerEvent): void {
    const v = this.values();
    if (!v.length || this.w() <= this.padL) return;
    const rect = (event.currentTarget as HTMLElement).getBoundingClientRect();
    const fx = (event.clientX - rect.left - this.padL) / (this.w() - this.padL);
    const i = Math.max(0, Math.min(v.length - 1, Math.round(fx * (v.length - 1))));
    const t = this.times()[i];
    this.hover.set({
      x: this.x(i, v.length),
      y: this.y(v[i]),
      v: v[i],
      time: t ? new Date(t).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' }) : '',
    });
  }

  protected format(v: number, short = false): string {
    const u = this.unit();
    if (u === 'ms') return v >= 1000 ? `${(v / 1000).toFixed(v >= 10000 || (short && v % 1000 === 0) ? 0 : 1)} s` : `${Math.round(v)} ms`;
    if (u === '%') return `${v >= 10 || short ? Math.round(v) : v.toFixed(1)}%`;
    if (u === '/min') return short ? `${Math.round(v)}` : `${Math.round(v).toLocaleString()} /min`;
    return `${Math.round(v)}`;
  }
}
