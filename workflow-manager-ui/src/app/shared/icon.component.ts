import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/** Circle as an SVG path (so every icon is just a list of `d` strings). */
const c = (cx: number, cy: number, r: number) =>
  `M${cx - r} ${cy}a${r} ${r} 0 1 0 ${r * 2} 0a${r} ${r} 0 1 0 ${-r * 2} 0`;

/** Hand-written 24x24 line icons (stroke = currentColor). */
const ICONS = {
  workflow: ['M3 7h4v4H3z', 'M17 3h4v4h-4z', 'M17 13h4v4h-4z', 'M7 9h4a2 2 0 0 0 2-2V5h4', 'M11 9a2 2 0 0 1 2 2v4h4'],
  library: ['M4 19.5V5a2 2 0 0 1 2-2h13v15H6a2 2 0 0 0-2 2v0a2 2 0 0 0 2 2h13', 'M9 7h6'],
  settings: ['M4 6h10', 'M18 6h2', 'M4 12h4', 'M12 12h8', 'M4 18h12', 'M20 18h0', c(16, 6, 2), c(10, 12, 2), c(18, 18, 2)],
  'chevron-down': ['M6 9l6 6 6-6'],
  'chevron-right': ['M9 6l6 6-6 6'],
  'chevron-left': ['M15 6l-6 6 6 6'],
  plus: ['M12 5v14', 'M5 12h14'],
  trash: ['M4 7h16', 'M9 7V4h6v3', 'M6 7l1 13h10l1-13', 'M10 11v6', 'M14 11v6'],
  rocket: ['M12 2.5c3.8 2.6 5.2 7.3 3.2 12.5H8.8C6.8 9.8 8.2 5.1 12 2.5z', c(12, 9, 1.7), 'M8.8 15 6 17.5l1 2.5 3-1.6', 'M15.2 15l2.8 2.5-1 2.5-3-1.6'],
  layout: ['M4 4h16v16H4z', 'M4 9h16', 'M9 9v11'],
  check: ['M5 12.5l4.5 4.5L19 7.5'],
  x: ['M6 6l12 12', 'M18 6L6 18'],
  lock: ['M6 11h12v9H6z', 'M8.5 11V8a3.5 3.5 0 0 1 7 0v3'],
  play: ['M8 5.5v13l10.5-6.5z'],
  clock: [c(12, 12, 8.5), 'M12 7.5V12l3 2'],
  rotate: ['M4 12a8 8 0 0 1 13.7-5.6L20 8.5', 'M20 4v4.5h-4.5', 'M20 12a8 8 0 0 1-13.7 5.6L4 15.5', 'M4 20v-4.5h4.5'],
  refresh: ['M20 11a8 8 0 1 0-2.3 5.7', 'M20 5v6h-6'],
  alert: ['M12 3.5L2.5 20h19z', 'M12 10v4.5', 'M12 17.5v.01'],
  info: [c(12, 12, 8.5), 'M12 11v5', 'M12 8v.01'],
  file: ['M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z', 'M14 3v5h5', 'M9 13h6', 'M9 17h4'],
  folder: ['M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z'],
  external: ['M14 4h6v6', 'M20 4l-9 9', 'M18 14v4a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4'],
  copy: ['M9 9h11v11H9z', 'M5 15H4V4h11v1'],
  edit: ['M4 20h4L19 9l-4-4L4 16z', 'M13.5 6.5l4 4'],
  save: ['M5 4h11l3 3v13H5z', 'M8 4v5h7V4', 'M8 20v-6h8v6'],
  terminal: ['M3 5h18v14H3z', 'M7 10l3 2.5L7 15', 'M12.5 15H17'],
  pause: ['M8 5v14', 'M16 5v14'],
  'arrow-down': ['M12 5v14', 'M6 13l6 6 6-6'],
  'arrow-right': ['M5 12h14', 'M13 6l6 6-6 6'],
  user: [c(12, 8, 4), 'M4 21a8 8 0 0 1 16 0'],
  users: [c(9, 8, 3.5), 'M2.5 20a6.5 6.5 0 0 1 13 0', 'M16 4.5a3.5 3.5 0 0 1 0 7', 'M18 14a6.5 6.5 0 0 1 3.5 6'],
  branch: [c(6, 5, 2), c(6, 19, 2), c(18, 7, 2), 'M6 7v10', 'M18 9a6 6 0 0 1-6 6H6'],
  repo: ['M5 4.5A1.5 1.5 0 0 1 6.5 3H19v15H6.5A1.5 1.5 0 0 0 5 19.5v0A1.5 1.5 0 0 0 6.5 21H19', 'M5 4.5v15', 'M9 7h6'],
  sparkle: ['M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z', 'M19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z'],
  search: [c(11, 11, 6.5), 'M20 20l-4.3-4.3'],
  plan: ['M8 5h11', 'M8 12h11', 'M8 19h11', 'M4 5h.01', 'M4 12h.01', 'M4 19h.01'],
  code: ['M8 7l-5 5 5 5', 'M16 7l5 5-5 5', 'M14 4l-4 16'],
  review: [c(11, 11, 6.5), 'M20 20l-4.3-4.3', 'M8.5 11l2 2 3.5-3.5'],
  deploy: ['M12 3c3 2 5 5.5 5 9.5L15 15H9l-2-2.5C7 8.5 9 5 12 3z', c(12, 9.5, 1.5), 'M9 15l-2.5 3.5L9 18', 'M15 15l2.5 3.5L15 18', 'M12 18v3'],
  test: ['M9 3h6', 'M10 3v6l-5 9a2 2 0 0 0 1.8 3h10.4A2 2 0 0 0 19 18l-5-9V3', 'M7.5 14h9'],
  architecture: ['M3 21h18', 'M5 21V10l7-5 7 5v11', 'M9 21v-6h6v6'],
  shield: ['M12 3l8 3v6c0 4.5-3.5 8-8 9-4.5-1-8-4.5-8-9V6z', 'M8.5 12l2.5 2.5 4.5-4.5'],
  history: ['M4 12a8 8 0 1 0 2.3-5.7', 'M4 4v5h5', 'M12 8v4l3 2'],
  stop: ['M6 6h12v12H6z'],
  activity: ['M3 12h4l3-8 4 16 3-8h4'],
  ticket: ['M3 8a2 2 0 0 0 0 4v0a2 2 0 0 1 0 4v2h18v-2a2 2 0 0 1 0-4v0a2 2 0 0 0 0-4V6H3z', 'M14 6v12'],
  bug: ['M9 7.5V6a3 3 0 0 1 6 0v1.5', 'M7 10a5 5 0 0 1 10 0v4a5 5 0 0 1-10 0z', 'M12 11v8', 'M3 13h4', 'M17 13h4', 'M4 8l3 2', 'M20 8l-3 2', 'M4 19l3-2', 'M20 19l-3-2'],
  gauge: ['M4 17a8 8 0 1 1 16 0', 'M12 17l4-6', c(12, 17, 1.2)],
  server: ['M4 4h16v6H4z', 'M4 14h16v6H4z', 'M8 7h.01', 'M8 17h.01'],
  cpu: ['M7 7h10v10H7z', 'M10 10h4v4h-4z', 'M10 3v4', 'M14 3v4', 'M10 17v4', 'M14 17v4', 'M3 10h4', 'M3 14h4', 'M17 10h4', 'M17 14h4'],
  link: ['M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1', 'M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1'],
  key: [c(8, 15, 4), 'M11 12l9-9', 'M17 6l3 3', 'M15 8l2 2'],
  upload: ['M12 16V4', 'M6 10l6-6 6 6', 'M4 20h16'],
  plug: ['M9 3v5', 'M15 3v5', 'M6 8h12v3a6 6 0 0 1-12 0z', 'M12 17v4'],
  book: ['M12 6c-2-1.5-5-2-8-1.5v14c3-.5 6 0 8 1.5 2-1.5 5-2 8-1.5v-14c-3-.5-6 0-8 1.5z', 'M12 6v14'],
  rule: ['M4 4h16v16H4z', 'M8 9h8', 'M8 13h8', 'M8 17h5'],
  layers: ['M12 3l9 5-9 5-9-5z', 'M3 13l9 5 9-5', 'M3 17.5l9 5 9-5'],
  message: ['M4 5h16v11H9l-5 4z', 'M8 9.5h8', 'M8 12.5h5'],
  eye: ['M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z', c(12, 12, 3)],
  'thumbs-up': ['M7 11v9H4v-9z', 'M7 11l4-8a2.5 2.5 0 0 1 2.5 2.5V9h5a2 2 0 0 1 2 2.3l-1.2 7A2 2 0 0 1 17.3 20H7'],
  spinner: ['M12 3a9 9 0 1 0 9 9'],
  dot: [c(12, 12, 3)],
  jira: ['M12 3l9 9-9 9-9-9z', 'M12 8.5L15.5 12 12 15.5 8.5 12z'],
} satisfies Record<string, string[]>;

export type IconName = keyof typeof ICONS;

export function isIconName(name: string): name is IconName {
  return name in ICONS;
}

@Component({
  selector: 'app-icon',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'icon', '[class.spin]': 'name() === "spinner"', 'aria-hidden': 'true' },
  template: `
    <svg
      [attr.width]="size()"
      [attr.height]="size()"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      [attr.stroke-width]="stroke()"
      stroke-linecap="round"
      stroke-linejoin="round"
    >
      @for (d of paths(); track $index) {
        <path [attr.d]="d" />
      }
    </svg>
  `,
  styles: `
    :host {
      display: inline-flex;
      flex: none;
      line-height: 0;
    }
    :host(.spin) svg {
      animation: icon-spin 0.9s linear infinite;
    }
    @keyframes icon-spin {
      to {
        transform: rotate(360deg);
      }
    }
  `,
})
export class IconComponent {
  readonly name = input.required<IconName | string>();
  readonly size = input<number>(16);
  readonly stroke = input<number>(1.75);

  protected readonly paths = computed(() => {
    const n = this.name();
    return isIconName(n) ? ICONS[n] : ICONS.sparkle;
  });
}
