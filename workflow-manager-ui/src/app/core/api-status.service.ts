import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { tap } from 'rxjs';
import { isUnreachable } from './api.service';

/** Tracks whether the Workflow Manager API answered the last request. Drives the global "not reachable" banner. */
@Injectable({ providedIn: 'root' })
export class ApiStatusService {
  readonly reachable = signal(true);
  /** Incremented when the user hits "Retry" so pages can reload. */
  readonly retryTick = signal(0);

  markUp(): void {
    if (!this.reachable()) {
      this.reachable.set(true);
      // Backend came back: let every screen reload its data.
      this.retryTick.update((n) => n + 1);
    }
  }
  markDown(): void {
    if (this.reachable()) this.reachable.set(false);
  }
  retry(): void {
    this.retryTick.update((n) => n + 1);
  }
}

export const apiStatusInterceptor: HttpInterceptorFn = (req, next) => {
  const status = inject(ApiStatusService);
  if (!req.url.startsWith('/api')) return next(req);
  return next(req).pipe(
    tap({
      next: () => status.markUp(),
      error: (err: unknown) => {
        if (err instanceof HttpErrorResponse && isUnreachable(err)) status.markDown();
        else status.markUp();
      },
    }),
  );
};
