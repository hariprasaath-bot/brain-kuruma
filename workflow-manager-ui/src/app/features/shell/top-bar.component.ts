import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { IconComponent } from '../../shared/icon.component';
import { PersonaPickerComponent } from './persona-picker.component';

@Component({
  selector: 'app-top-bar',
  imports: [RouterLink, RouterLinkActive, IconComponent, PersonaPickerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header>
      <a class="brand" routerLink="/workflows">
        <span class="logo">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">
            <path d="M4 17l4-10 3 7 2.5-5L20 17" />
          </svg>
        </span>
        <span class="name">AIDLC <strong>Factory</strong></span>
      </a>

      <nav>
        <a routerLink="/workflows" routerLinkActive="active"><app-icon name="workflow" />Workflows</a>
        <a routerLink="/monitoring" routerLinkActive="active"><app-icon name="activity" />Monitoring</a>
        <a routerLink="/team" routerLinkActive="active"><app-icon name="users" />Team</a>
        <a routerLink="/library" routerLinkActive="active"><app-icon name="library" />Library</a>
        <a routerLink="/settings" routerLinkActive="active"><app-icon name="settings" />Settings</a>
      </nav>

      <div class="spacer"></div>
      <span class="acting">Acting as</span>
      <app-persona-picker />
    </header>
  `,
  styles: `
    :host {
      position: sticky;
      top: 0;
      z-index: 50;
      display: block;
      background: rgb(255 255 255 / 0.92);
      backdrop-filter: saturate(1.4) blur(8px);
      border-bottom: 1px solid var(--border);
    }
    header {
      display: flex;
      align-items: center;
      gap: 24px;
      height: var(--topbar-h);
      max-width: 1600px;
      margin: 0 auto;
      padding: 0 32px;
    }
    .brand {
      display: flex;
      align-items: center;
      gap: 10px;
      color: var(--ink);
      text-decoration: none !important;
      font-size: 15px;
      letter-spacing: -0.01em;
    }
    .brand strong {
      font-weight: 700;
    }
    .logo {
      display: grid;
      place-items: center;
      width: 30px;
      height: 30px;
      border-radius: 8px;
      background: linear-gradient(135deg, #4f46e5, #6366f1);
      box-shadow: 0 2px 6px rgb(79 70 229 / 0.35);
    }
    nav {
      display: flex;
      gap: 4px;
    }
    nav a {
      display: inline-flex;
      align-items: center;
      gap: 7px;
      height: 34px;
      padding: 0 12px;
      border-radius: 8px;
      color: var(--muted);
      font-weight: 560;
      font-size: 13.5px;
      text-decoration: none !important;
      transition: background 0.15s, color 0.15s;
    }
    nav a:hover {
      background: var(--surface-3);
      color: var(--ink);
    }
    nav a.active {
      background: var(--accent-soft);
      color: var(--accent);
    }
    .spacer {
      flex: 1;
    }
    .acting {
      font-size: 12px;
      color: var(--muted);
    }
    @media (max-width: 900px) {
      header {
        padding: 0 16px;
        gap: 12px;
      }
      .acting,
      .brand .name {
        display: none;
      }
      nav a {
        padding: 0 8px;
      }
    }
  `,
})
export class TopBarComponent {}
