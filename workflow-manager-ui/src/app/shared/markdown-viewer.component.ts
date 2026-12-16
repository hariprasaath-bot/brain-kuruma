import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { marked } from 'marked';

marked.setOptions({ gfm: true, breaks: false });

/** Renders markdown with `marked`. Output goes through Angular's HTML sanitizer via [innerHTML]. */
@Component({
  selector: 'app-markdown-viewer',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<div class="md" [innerHTML]="html()"></div>`,
})
export class MarkdownViewerComponent {
  readonly content = input<string | null | undefined>('');

  protected readonly html = computed(() => {
    const src = withFrontMatterAsCode(this.content() ?? '');
    try {
      return marked.parse(src, { async: false }) as string;
    } catch {
      return `<pre>${escapeHtml(src)}</pre>`;
    }
  });
}

function escapeHtml(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

/** Pack files start with YAML front matter; show it as a YAML block instead of letting it render as a heading. */
function withFrontMatterAsCode(src: string): string {
  const m = /^---\r?\n([\s\S]*?)\r?\n---\r?\n?/.exec(src);
  return m ? '```yaml\n' + m[1] + '\n```\n\n' + src.slice(m[0].length) : src;
}
