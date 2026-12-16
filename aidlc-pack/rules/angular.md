---
id: angular
title: Angular conventions
applies: globs
globs: ["**/*.ts", "**/*.html", "**/*.scss", "**/angular.json"]
---

- Angular 17+ standalone components, signals for local state, the new control flow (`@if`, `@for`).
- One feature per folder: `features/<name>/` with its components, a `*.service.ts` for HTTP, and typed models.
- HTTP goes through services that return typed `Observable`s; components do not build URLs.
- Use `OnPush`-friendly patterns: signals or the `async` pipe, no manual subscriptions without `takeUntilDestroyed`.
- Forms: reactive forms with validators that mirror the backend's validation.
- Tests: component tests with `TestBed` for new components; service tests with `HttpTestingController`.
- No secrets or environment URLs hard-coded in components; use `environment.ts`.
