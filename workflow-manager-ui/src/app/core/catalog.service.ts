import { Injectable, computed, inject, signal } from '@angular/core';
import { ApiService } from './api.service';
import { Agent, Harness, LifecyclePhase, Settings } from './models';

/**
 * Reference data that rarely changes: lifecycle, agents, harnesses and settings.
 * Loaded once (and re-loaded on demand) and shared by every screen.
 */
@Injectable({ providedIn: 'root' })
export class CatalogService {
  private readonly api = inject(ApiService);

  readonly lifecycle = signal<LifecyclePhase[]>([]);
  readonly agents = signal<Agent[]>([]);
  readonly harnesses = signal<Harness[]>([]);
  readonly settings = signal<Settings | null>(null);

  readonly phaseOrder = computed(() => this.lifecycle().map((p) => p.id));

  constructor() {
    this.load();
  }

  load(): void {
    this.api.lifecycle().subscribe({ next: (v) => this.lifecycle.set(v ?? []), error: () => {} });
    this.api.agents().subscribe({ next: (v) => this.agents.set(v ?? []), error: () => {} });
    this.reloadHarnesses();
    this.reloadSettings();
  }

  reloadHarnesses(): void {
    this.api.harnesses().subscribe({ next: (v) => this.harnesses.set(v ?? []), error: () => {} });
  }

  reloadSettings(): void {
    this.api.settings().subscribe({ next: (v) => this.settings.set(v), error: () => {} });
  }

  phase(id: string): LifecyclePhase | undefined {
    return this.lifecycle().find((p) => p.id === id);
  }

  agent(id: string): Agent | undefined {
    return this.agents().find((a) => a.id === id);
  }

  agentName(id: string): string {
    return this.agent(id)?.name ?? id;
  }

  harness(id: string): Harness | undefined {
    return this.harnesses().find((h) => h.id === id);
  }

  harnessName(id: string): string {
    return this.harness(id)?.name ?? id;
  }
}
