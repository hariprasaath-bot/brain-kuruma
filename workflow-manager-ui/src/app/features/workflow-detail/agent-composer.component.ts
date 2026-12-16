import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { CatalogService } from '../../core/catalog.service';
import { Agent, Harness, Run, Workflow } from '../../core/models';
import { PersonaService } from '../../core/persona.service';
import { IconComponent } from '../../shared/icon.component';
import { PhaseView } from './workflow-detail.store';

const PROMPTS: Record<string, (key: string, title: string) => string> = {
  sme: (k) => `Analyse ${k} and produce SME level steps: impacted repositories, components, risks and open questions.`,
  architecture: (k) =>
    `Design the solution architecture for ${k}: components, API and data changes, and an ADR for the key decision.`,
  'dev-plan': (k) => `Create an implementation plan for ${k} from the approved architecture, broken down per repository and task.`,
  'dev-build': (k) => `Implement ${k} on the feature branch following the approved plan, including unit tests.`,
  'dev-review': (k) => `Review the changes for ${k} against the plan, the coding rules and the test coverage.`,
  'uat-deploy': (k) => `Deploy the ${k} feature branch to UAT and report the deployment status and smoke test results.`,
  'qa-verify': (k) => `Verify ${k} in UAT against the acceptance criteria and produce a QA report.`,
};

export function suggestPrompt(phaseId: string, agent: Agent, wf: Workflow): string {
  const fn = PROMPTS[phaseId];
  return fn ? fn(wf.key, wf.title) : `Run the ${agent.name} for ${wf.key}: ${wf.title}`;
}

/** Prompt composer: prompt + harness + model, then POST .../runs. */
@Component({
  selector: 'app-agent-composer',
  imports: [FormsModule, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './agent-composer.component.html',
  styleUrl: './agent-composer.component.scss',
})
export class AgentComposerComponent {
  private readonly api = inject(ApiService);
  protected readonly catalog = inject(CatalogService);
  private readonly personas = inject(PersonaService);

  readonly agent = input.required<Agent>();
  readonly phase = input.required<PhaseView>();
  readonly workflow = input.required<Workflow>();
  readonly triggered = output<Run>();
  readonly back = output<void>();

  protected readonly prompt = signal('');
  protected readonly harnessId = signal<string>('');
  protected readonly submitting = signal(false);
  protected readonly error = signal('');

  protected readonly harnesses = computed(() => this.catalog.harnesses());
  protected readonly harness = computed<Harness | undefined>(() => this.harnesses().find((h) => h.id === this.harnessId()));
  protected readonly changeRequests = computed(() => this.phase().feedback.filter((f) => f.type === 'changes'));

  protected readonly model = computed(() => {
    const h = this.harness();
    const s = this.catalog.settings();
    if (!h) return { label: '—', hint: '' };
    if (h.supportsByom && s?.byom?.model) return { label: s.byom.model, hint: `BYOM · ${s.byom.baseUrl}` };
    const own = h.id === 'opencode' ? s?.harness?.opencodeModel : h.id === 'cursor' ? s?.harness?.cursorModel : h.id === 'claude' ? s?.harness?.claudeModel : '';
    if (own) return { label: own, hint: 'Set in Settings → Harnesses' };
    return { label: `${h.name} default`, hint: 'Model is managed by the harness' };
  });

  constructor() {
    // Prefill the prompt whenever the agent changes.
    // (Keyed on ids only so background workflow refreshes never overwrite what the user typed.)
    const promptKey = computed(() => `${this.agent().id}|${this.phase().id}|${this.workflow().key}`);
    effect(() => {
      promptKey();
      untracked(() => this.resetPrompt());
    });
    // Pick a default harness: settings default if available, else the first available one.
    effect(() => {
      const list = this.harnesses();
      const def = this.catalog.settings()?.harness?.default;
      const current = untracked(() => this.harnessId());
      if (current && list.some((h) => h.id === current && h.available)) return;
      const pick =
        list.find((h) => h.id === def && h.available) ?? list.find((h) => h.available) ?? list.find((h) => h.id === def);
      if (pick) this.harnessId.set(pick.id);
    });
  }

  selectHarness(h: Harness): void {
    if (h.available) this.harnessId.set(h.id);
  }

  resetPrompt(): void {
    this.prompt.set(suggestPrompt(this.phase().id, this.agent(), this.workflow()));
  }

  trigger(): void {
    const harness = this.harnessId();
    if (!harness || !this.prompt().trim() || this.submitting()) return;
    this.submitting.set(true);
    this.error.set('');
    this.api
      .triggerRun(this.workflow().key, this.phase().id, {
        agentId: this.agent().id,
        harness,
        prompt: this.prompt().trim(),
        persona: this.personas.selectedId(),
      })
      .subscribe({
        next: (run) => {
          this.submitting.set(false);
          this.triggered.emit(run);
        },
        error: (err) => {
          this.submitting.set(false);
          this.error.set(
            (err as { status?: number })?.status === 409
              ? apiErrorMessage(err, 'This phase cannot run right now (another run may be active).')
              : apiErrorMessage(err, 'Could not trigger the agent'),
          );
        },
      });
  }
}
