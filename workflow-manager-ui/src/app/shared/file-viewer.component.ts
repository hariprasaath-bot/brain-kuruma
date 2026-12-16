import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { fileKind, prettyJson } from '../core/format';
import { MarkdownViewerComponent } from './markdown-viewer.component';

/** Picks a renderer from the file extension: markdown, pretty JSON or plain text. */
@Component({
  selector: 'app-file-viewer',
  imports: [MarkdownViewerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @switch (kind()) {
      @case ('markdown') {
        <app-markdown-viewer [content]="content()" />
      }
      @case ('json') {
        <pre class="code-block">{{ json() }}</pre>
      }
      @default {
        <pre class="code-block">{{ content() }}</pre>
      }
    }
  `,
})
export class FileViewerComponent {
  readonly path = input.required<string>();
  readonly content = input<string>('');

  protected readonly kind = computed(() => fileKind(this.path()));
  protected readonly json = computed(() => prettyJson(this.content()));
}
