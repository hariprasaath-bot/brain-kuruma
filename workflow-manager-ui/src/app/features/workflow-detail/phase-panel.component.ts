import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { CatalogService } from '../../core/catalog.service';
import { formatDateTime, fileName, relativeTime } from '../../core/format';
import { Agent, Run, Workflow } from '../../core/models';
import { PersonaService } from '../../core/persona.service';
import { RUNNABLE } from '../../core/status';
import { IconComponent } from '../../shared/icon.component';
import { MarkdownViewerComponent } from '../../shared/markdown-viewer.component';
import { PersonaBadgeComponent } from '../../shared/persona-badge.component';
import { StatusBadgeComponent } from '../../shared/status-badge.component';
import { AgentComposerComponent } from './agent-composer.component';
import { ManualApprovalComponent } from './manual-approval.component';
import { PhaseView, WorkflowDetailStore } from './workflow-detail.store';

/** Details + actions for the selected phase: agents, composer, ownership hints, feedback. */
@Component({
  selector: 'app-phase-panel',
  imports: [IconComponent, PersonaBadgeComponent, StatusBadgeComponent, MarkdownViewerComponent, AgentComposerComponent, ManualApprovalComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './phase-panel.component.html',
  styleUrl: './phase-panel.component.scss',
})
export class PhasePanelComponent {
  protected readonly store = inject(WorkflowDetailStore);
  protected readonly personas = inject(PersonaService);
  private readonly catalog = inject(CatalogService);

  readonly phase = input.required<PhaseView>();
  readonly workflow = input.required<Workflow>();
  readonly showConsole = output<void>();

  protected readonly composerAgentId = signal<string | null>(null);
  protected readonly requirementOpen = signal(true);

  protected readonly formatDateTime = formatDateTime;
  protected readonly relativeTime = relativeTime;
  protected readonly fileName = fileName;

  protected readonly isOwner = computed(() => this.phase().persona === this.personas.selectedId());
  protected readonly runnable = computed(() => RUNNABLE.includes(this.phase().status) && this.phase().agents.length > 0);
  protected readonly isRequirement = computed(() => this.phase().id === 'requirement');
  /** An epic's last phase: it tracks the stories instead of running an agent. */
  protected readonly isStories = computed(() => this.phase().id === 'stories');
  protected readonly isPlaceholder = computed(() => !!this.phase().placeholder);
  /** Open and approvable without a run (lifecycle manualApproval). */
  protected readonly canApproveManually = computed(
    () => !!this.phase().manualApproval && RUNNABLE.includes(this.phase().status),
  );
  protected readonly storyReady = computed(() => this.workflow().status === 'completed');

  protected summaryOf(phaseId: string): string | null {
    const p = this.workflow().phases.find((x) => x.id === phaseId);
    return p?.status === 'approved' ? (p.summary ?? 'Approved') : null;
  }
  protected readonly isTerminal = computed(() => this.phase().id === 'ready' || (!this.phase().agents.length && !this.isRequirement()));

  /** Agents of this phase usable by the selected persona. */
  protected readonly agents = computed<Agent[]>(() => {
    const phase = this.phase();
    const persona = this.personas.selectedId();
    const all = this.catalog.agents();
    const byPhase = phase.agents.map(
      (id) =>
        all.find((a) => a.id === id) ??
        ({
          id,
          name: id,
          description: '',
          persona: phase.persona ?? '',
          phase: phase.id,
          skills: [],
          rules: [],
          outputs: [],
          icon: 'sparkle',
        } satisfies Agent),
    );
    return byPhase.filter((a) => !a.persona || a.persona === persona);
  });

  protected readonly composerAgent = computed(() => this.agents().find((a) => a.id === this.composerAgentId()) ?? null);

  protected readonly feedback = computed(() => [...this.phase().feedback].reverse());
  protected readonly hasChangeRequests = computed(() => this.phase().feedback.some((f) => f.type === 'changes'));

  protected readonly phaseArtifacts = computed(() => this.phase().artifacts ?? []);

  protected readonly ownerName = computed(() => this.personas.name(this.phase().persona));
  protected readonly approverName = computed(() => this.personas.name(this.phase().approver));

  constructor() {
    // Close the composer when switching phase or persona; open it directly when there is only one agent.
    // Keyed on a string so periodic workflow refreshes don't reset what the user is doing.
    const key = computed(
      () =>
        `${this.phase().id}|${this.personas.selectedId()}|${this.runnable()}|${this.isOwner()}|` +
        this.agents()
          .map((a) => a.id)
          .join(','),
    );
    effect(() => {
      key();
      const agents = untracked(() => this.agents());
      const auto = agents.length === 1 && untracked(() => this.runnable() && this.isOwner());
      this.composerAgentId.set(auto ? agents[0].id : null);
    });
  }

  switchToOwner(): void {
    const id = this.phase().persona;
    if (id) this.personas.select(id);
  }

  onTriggered(run: Run): void {
    this.composerAgentId.set(null);
    this.store.onRunTriggered(run);
    this.showConsole.emit();
  }
}
