import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { ApiService } from '../../core/api.service';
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
      <app-dialog [title]="fileName(v.path)" [subtitle]="v.path" [size]="isHtml(v.path) && !raw() ? 'xl' : 'lg'" (closed)="store.closeArtifact()">
        @if (v.loading) {
          <app-loading label="Loading artifact…" />
        } @else if (v.error) {
          <div class="callout callout-red"><app-icon name="alert" [size]="16" /> {{ v.error }}</div>
        } @else {
          @if (isHtml(v.path) && !raw()) {
            <div class="mock-frame">
              <iframe [src]="previewUrl(v.path)" sandbox="allow-same-origin" referrerpolicy="no-referrer" [title]="'Preview of ' + v.path"></iframe>
            </div>
            <p class="mock-note">
              <app-icon name="shield" [size]="13" /> Static preview: scripts and outside requests are blocked. Dashed outlines mark what is new.
            </p>
          } @else if (raw() && kind(v.path) !== 'text') {
            <pre class="code-block">{{ v.content }}</pre>
          } @else {
            <app-file-viewer [path]="v.path" [content]="v.content ?? ''" />
          }
        }
        <ng-container dialog-footer>
          @if (!v.loading && !v.error) {
            @if (isHtml(v.path)) {
              <button class="btn btn-ghost btn-sm" type="button" (click)="raw.set(!raw())">
                <app-icon [name]="raw() ? 'eye' : 'code'" [size]="14" /> {{ raw() ? 'Preview' : 'Source' }}
              </button>
              <a class="btn btn-ghost btn-sm" [href]="fileUrl(v.path)" target="_blank" rel="noopener">
                <app-icon name="external" [size]="14" /> Open in new tab
              </a>
            } @else if (kind(v.path) !== 'text') {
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
  styles: `
    .mock-frame {
      border: 1px solid var(--border);
      border-radius: 8px;
      overflow: hidden;
      background: #fff;
    }
    iframe {
      display: block;
      width: 100%;
      height: 68vh;
      border: 0;
    }
    .mock-note {
      display: flex;
      align-items: center;
      gap: 6px;
      margin: 8px 0 0;
      font-size: 12px;
      color: var(--muted);
    }
  `,
})
export class ArtifactViewerComponent {
  private readonly api = inject(ApiService);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly urls = new Map<string, SafeResourceUrl>();

  protected isHtml(path: string): boolean {
    return /\.html?$/i.test(path);
  }

  protected fileUrl(path: string): string {
    return this.api.artifactFileUrl(this.store.workflow()?.key ?? '', path);
  }

  /** Same-origin URL from our own API (the HTML is shown in a sandbox with no scripts). */
  protected previewUrl(path: string): SafeResourceUrl {
    const url = this.fileUrl(path);
    let safe = this.urls.get(url);
    if (!safe) {
      safe = this.sanitizer.bypassSecurityTrustResourceUrl(url);
      this.urls.set(url, safe);
    }
    return safe;
  }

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
