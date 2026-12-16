import { ChangeDetectionStrategy, Component, WritableSignal, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { ApiService, apiErrorMessage } from '../../core/api.service';
import { ApiStatusService } from '../../core/api-status.service';
import { CatalogService } from '../../core/catalog.service';
import { Settings, SettingsUpdate, TestResult } from '../../core/models';
import { IconComponent } from '../../shared/icon.component';
import { ErrorComponent, LoadingComponent } from '../../shared/state-views.component';
import { McpPreviewComponent } from './mcp-preview.component';

type TestState = { busy: boolean; result: TestResult | null };

function blankForm(): Settings {
  return {
    byom: { baseUrl: '', model: '', apiKeySet: false },
    jira: { baseUrl: '', authType: 'cloud', email: '', tokenSet: false },
    gitlab: { baseUrl: '', tokenSet: false },
    harness: {
      default: 'opencode',
      opencodeCommand: '',
      cursorCommand: '',
      claudeCommand: '',
      opencodeModel: '',
      cursorModel: '',
      claudeModel: '',
    },
    workspace: { root: '', keepWorkspace: false },
  };
}

@Component({
  selector: 'app-settings-page',
  imports: [FormsModule, IconComponent, LoadingComponent, ErrorComponent, McpPreviewComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './settings-page.component.html',
  styleUrl: './settings-page.component.scss',
})
export class SettingsPageComponent {
  private readonly api = inject(ApiService);
  private readonly apiStatus = inject(ApiStatusService);
  protected readonly catalog = inject(CatalogService);

  protected readonly loading = signal(false);
  protected readonly loadError = signal('');
  protected readonly saving = signal(false);
  protected readonly saveMsg = signal<{ ok: boolean; text: string } | null>(null);

  /** Last saved state (to compute dirtiness). */
  private readonly original = signal<Settings | null>(null);
  /** Editable copy bound with ngModel. A version counter makes edits observable for `dirty`. */
  protected form: Settings = blankForm();
  protected readonly version = signal(0);

  // Write-only secrets: only sent when typed.
  protected secrets = { byomKey: '', jiraToken: '', gitlabToken: '' };

  protected readonly modelTest = signal<TestState>({ busy: false, result: null });
  protected readonly jiraTest = signal<TestState>({ busy: false, result: null });

  protected readonly dirty = computed(() => {
    this.version();
    const o = this.original();
    if (!o) return false;
    return (
      JSON.stringify(this.form) !== JSON.stringify(o) ||
      !!this.secrets.byomKey ||
      !!this.secrets.jiraToken ||
      !!this.secrets.gitlabToken
    );
  });

  constructor() {
    effect(() => {
      this.apiStatus.retryTick();
      untracked(() => this.load());
    });
  }

  touch(): void {
    this.version.update((v) => v + 1);
    this.saveMsg.set(null);
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set('');
    this.api.settings().subscribe({
      next: (s) => {
        this.apply(s);
        this.loading.set(false);
      },
      error: (err) => {
        this.loading.set(false);
        this.loadError.set(apiErrorMessage(err, 'Could not load settings'));
      },
    });
  }

  private apply(s: Settings): void {
    const merged: Settings = {
      byom: { ...blankForm().byom, ...s.byom },
      jira: { ...blankForm().jira, ...s.jira },
      gitlab: { ...blankForm().gitlab, ...s.gitlab },
      harness: { ...blankForm().harness, ...s.harness },
      workspace: { ...blankForm().workspace, ...s.workspace },
    };
    this.original.set(structuredClone(merged));
    this.form = structuredClone(merged);
    this.secrets = { byomKey: '', jiraToken: '', gitlabToken: '' };
    this.catalog.settings.set(merged);
    this.touch();
  }

  private buildUpdate(): SettingsUpdate {
    const f = this.form;
    const s = this.secrets;
    return {
      byom: { baseUrl: f.byom.baseUrl, model: f.byom.model, ...(s.byomKey ? { apiKey: s.byomKey } : {}) },
      jira: {
        baseUrl: f.jira.baseUrl,
        authType: f.jira.authType,
        email: f.jira.email,
        ...(s.jiraToken ? { token: s.jiraToken } : {}),
      },
      gitlab: { baseUrl: f.gitlab.baseUrl, ...(s.gitlabToken ? { token: s.gitlabToken } : {}) },
      harness: { ...f.harness },
      workspace: { ...f.workspace },
    };
  }

  save(): void {
    if (this.saving()) return;
    this.saving.set(true);
    this.saveMsg.set(null);
    this.api.saveSettings(this.buildUpdate()).subscribe({
      next: (s) => {
        this.saving.set(false);
        this.apply(s);
        this.catalog.reloadHarnesses();
        this.saveMsg.set({ ok: true, text: 'Settings saved' });
      },
      error: (err) => {
        this.saving.set(false);
        this.saveMsg.set({ ok: false, text: apiErrorMessage(err, 'Could not save settings') });
      },
    });
  }

  discard(): void {
    const o = this.original();
    if (!o) return;
    this.form = structuredClone(o);
    this.secrets = { byomKey: '', jiraToken: '', gitlabToken: '' };
    this.touch();
  }

  testModel(): void {
    this.runTest(this.modelTest, this.api.testModel(this.buildUpdate()));
  }

  testJira(): void {
    this.runTest(this.jiraTest, this.api.testJira(this.buildUpdate()));
  }

  private runTest(state: WritableSignal<TestState>, req: Observable<TestResult>): void {
    state.set({ busy: true, result: null });
    req.subscribe({
      next: (r) => state.set({ busy: false, result: r }),
      error: (err) => state.set({ busy: false, result: { ok: false, message: apiErrorMessage(err, 'Test failed') } }),
    });
  }
}
