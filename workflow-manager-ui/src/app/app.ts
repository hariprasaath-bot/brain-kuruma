import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { TopBarComponent } from './features/shell/top-bar.component';
import { ApiBannerComponent } from './features/shell/api-banner.component';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, TopBarComponent, ApiBannerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-top-bar />
    <app-api-banner />
    <main>
      <router-outlet />
    </main>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      min-height: 100vh;
    }
    main {
      flex: 1;
    }
  `,
})
export class App {}
