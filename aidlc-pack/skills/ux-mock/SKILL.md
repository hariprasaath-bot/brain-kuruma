---
name: ux-mock
description: Write design.md and a static HTML/CSS mock of the changed screens, styled with the existing app's own CSS.
---

# UX design and HTML mock

## design.md

Write `aidlc-docs/{key}/ux/design.md` with these sections:

1. **Summary**: what changes for the user, in 2 or 3 lines.
2. **Screens**: a table of screen · route or page · source files (`repos/<name>/...`) · change (new, changed).
3. **User flow**: numbered steps the user takes, including where the flow starts and ends.
4. **Layout and components**: for each screen, what goes where, using the app's own component names (for example `order-status-badge`, `.card`, `.btn-primary`).
5. **States**: empty, loading, error, validation messages, disabled and success states.
6. **Copy**: every new label, button text, heading and message, matching the app's wording style.
7. **Styles used**: the tokens and classes you reused, with the file they come from (`repos/<name>/src/styles/theme.css: --color-primary`). Name any new style and why the existing ones did not fit.
8. **Accessibility**: labels, focus order, keyboard use, contrast, and what screen readers announce.
9. **Notes for developers**: the files or components to change, and anything the mock simplifies.
10. **Open questions**.

## The mock

Write `aidlc-docs/{key}/ux/mock/index.html` and `aidlc-docs/{key}/ux/mock/styles.css`.

- **Collect the real styles first.** Copy the app's design tokens (CSS custom properties, colour, font, spacing and radius values) and the classes the screen uses into `styles.css`, with a comment naming the source file of each block. Do not invent a new look. If the app uses SCSS or Angular component styles, write the compiled CSS equivalent by hand.
- **Rebuild the screen around the change.** Reproduce the page frame (header, navigation, page title, the surrounding cards or tables) so the change is seen in context, using the app's real markup and class names where you can read them.
- **Mark what is new.** Give new or changed elements the class `ux-new` and add this rule at the end of `styles.css`, so reviewers can spot them:
  `.ux-new { outline: 2px dashed #f59e0b; outline-offset: 3px; }`
  Add a one-line legend at the top of the page: "Dashed outline = new or changed in {key}".
- **Show the states.** Show the main state first, then the empty, error and validation states lower on the page, each under a small heading. Use realistic data from the domain (real-looking order numbers, names and amounts), never lorem ipsum.
- **Several screens:** one HTML file per screen (`mock/order-details.html`), with `index.html` listing and linking them, and every page linking `styles.css`.
- **Static only.** HTML and CSS only: no `<script>`, no inline event handlers, no external URLs (fonts, CDNs, images). Use system fonts or the app's font stack, inline SVG for icons, and relative links. The mock is shown in a sandbox that blocks scripts and external requests.
- The mock must open directly in a browser and look right at 1280 px wide.
