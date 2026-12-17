import { Injectable, computed, effect, inject, signal } from '@angular/core';
import { ApiService } from './api.service';
import { Persona } from './models';

const STORAGE_KEY = 'aidlc.persona';
const DEFAULT_PERSONA = 'architect';

/** Fallback so the shell still renders a sensible persona list when the API is down. */
const FALLBACK_PERSONAS: Persona[] = [
  { id: 'product-owner', name: 'Product Owner', description: 'Owns the requirement in Jira', color: '#7c3aed', agents: [], approves: [] },
  { id: 'architect', name: 'Architect', description: 'Starts the workflow, runs the SME analysis and designs the solution', color: '#0891b2', agents: [], approves: [] },
  { id: 'developer', name: 'Developer', description: 'Plans, builds and reviews the change', color: '#059669', agents: [], approves: [] },
  { id: 'devops', name: 'DevOps', description: 'Deploys to UAT', color: '#d97706', agents: [], approves: [] },
  { id: 'qa', name: 'QA', description: 'Verifies the change in UAT', color: '#db2777', agents: [], approves: [] },
];

/** Global "who am I" state. No login: the selected persona is sent in request bodies where it matters. */
@Injectable({ providedIn: 'root' })
export class PersonaService {
  private readonly api = inject(ApiService);

  readonly personas = signal<Persona[]>(FALLBACK_PERSONAS);
  readonly loaded = signal(false);
  readonly selectedId = signal<string>(readStored());
  readonly selected = computed<Persona>(
    () => this.byId(this.selectedId()) ?? this.personas()[0] ?? FALLBACK_PERSONAS[1],
  );

  constructor() {
    effect(() => {
      try {
        localStorage.setItem(STORAGE_KEY, this.selectedId());
      } catch {
        /* storage unavailable: keep in memory */
      }
    });
    this.load();
  }

  load(): void {
    this.api.personas().subscribe({
      next: (list) => {
        if (list?.length) this.personas.set(list);
        this.loaded.set(true);
      },
      error: () => this.loaded.set(false),
    });
  }

  select(id: string): void {
    this.selectedId.set(id);
  }

  byId(id: string | null | undefined): Persona | undefined {
    if (!id) return undefined;
    return this.personas().find((p) => p.id === id);
  }

  name(id: string | null | undefined): string {
    if (!id) return '—';
    return this.byId(id)?.name ?? humanize(id);
  }
}

function readStored(): string {
  try {
    const stored = localStorage.getItem(STORAGE_KEY);
    // Team Lead was merged into Architect.
    return !stored || stored === 'team-lead' ? DEFAULT_PERSONA : stored;
  } catch {
    return DEFAULT_PERSONA;
  }
}

export function humanize(id: string): string {
  return id
    .split(/[-_]/)
    .filter(Boolean)
    .map((w) => w[0].toUpperCase() + w.slice(1))
    .join(' ');
}

export function initials(name: string): string {
  const parts = name.trim().split(/\s+/);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}
