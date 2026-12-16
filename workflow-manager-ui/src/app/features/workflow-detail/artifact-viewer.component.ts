import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { fileKind, fileName } from '../../core/format';
import { DialogComponent } from '../../shared/dialog.component';
import { FileViewerComponent } from '../../shared/file-viewer.component';
import { IconComponent } from '../../shared/icon.component';
import { LoadingComponent } from '../../shared/state-views.component';
import { WorkflowDetailStore } from './workflow-detail.store';

/** Modal viewer for a workflow artifact (markdown rendered, JSON pretty-printed, text in <pre>). */
@Component({
  selector: 'app-artifact-viewer',
  imports: [DialogComponent, FileViewerComponent, IconComponent, LoadingComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (store.viewer(); as v) {
      <app-dialog [title]="fileName(v.path)" [subtitle]="v.path" size="lg" (closed)="store.closeArtifact()">
        @if (v.loading) {
          <app-loading label="Loading artifact…" />
        } @else if (v.error) {
          <div class="callout callout-red"><app-icon name="alert" [size]="16" /> {{ v.error }}</div>
        } @else {
          @if (raw() && kind(v.path) !== 'text') {
            <pre class="code-block">{{ v.content }}</pre>
          } @else {
            <app-file-viewer [path]="v.path" [content]="v.content ?? ''" />
          }
        }
        <ng-container dialog-footer>
          @if (!v.loading && !v.error) {
            @if (kind(v.path) !== 'text') {
              <button class="btn btn-ghost btn-sm" type="button" (click)="raw.set(!raw())">
                <app-icon [name]="raw() ? 'eye' : 'code'" [size]="14" /> {{ raw() ? 'Rendered' : 'Raw' }}
              </button>
            }
            <span class="grow"></span>
            <button class="btn btn-secondary btn-sm" type="button" (click)="copy(v.content ?? '')">
              <app-icon [name]="copied() ? 'check' : 'copy'" [size]="14" /> {{ copied() ? 'Copied' : 'Copy' }}
            </button>
          }
          <button class="btn btn-primary btn-sm" type="button" (click)="store.closeArtifact()">Close</button>
        </ng-container>
      </app-dialog>
    }
  `,
})
export class ArtifactViewerComponent {
  protected readonly store = inject(WorkflowDetailStore);
  protected readonly fileName = fileName;
  protected readonly kind = fileKind;
  protected readonly raw = signal(false);
  protected readonly copied = signal(false);
  protected readonly hasViewer = computed(() => !!this.store.viewer());

  copy(text: string): void {
    navigator.clipboard?.writeText(text).then(
      () => {
        this.copied.set(true);
        setTimeout(() => this.copied.set(false), 1500);
      },
      () => {},
    );
  }
}
