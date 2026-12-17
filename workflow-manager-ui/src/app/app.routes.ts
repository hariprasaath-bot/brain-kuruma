import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'workflows' },
  {
    path: 'workflows',
    title: 'Workflows · AIDLC Factory',
    loadComponent: () => import('./features/workflows/workflows-page.component').then((m) => m.WorkflowsPageComponent),
  },
  {
    path: 'workflows/:key',
    title: 'Workflow · AIDLC Factory',
    loadComponent: () =>
      import('./features/workflow-detail/workflow-detail-page.component').then((m) => m.WorkflowDetailPageComponent),
  },
  {
    path: 'monitoring',
    title: 'Monitoring · AIDLC Factory',
    loadComponent: () => import('./features/monitoring/monitoring-page.component').then((m) => m.MonitoringPageComponent),
  },
  {
    path: 'team',
    title: 'Team · AIDLC Factory',
    loadComponent: () => import('./features/team/team-page.component').then((m) => m.TeamPageComponent),
  },
  {
    path: 'library',
    title: 'Library · AIDLC Factory',
    loadComponent: () => import('./features/library/library-page.component').then((m) => m.LibraryPageComponent),
  },
  {
    path: 'settings',
    title: 'Settings · AIDLC Factory',
    loadComponent: () => import('./features/settings/settings-page.component').then((m) => m.SettingsPageComponent),
  },
  { path: '**', redirectTo: 'workflows' },
];
