---
id: angular-standards
title: Angular project standards
personas: [team-lead, architect, developer]
---

# Angular project standards

| Topic | Standard |
|---|---|
| Version | Angular 17+ standalone; Node 20+ |
| Structure | `src/app/core` (http, auth, models), `src/app/features/<feature>`, `src/app/shared` |
| State | Signals in components; services expose typed Observables |
| API base | `environment.apiBaseUrl`; dev proxy `proxy.conf.json` to the Spring Boot backend |
| Build / test | `npm run build`, `npm test -- --watch=false` |
| UX | Disable actions while pending; show backend `ProblemDetail.detail` on errors |
