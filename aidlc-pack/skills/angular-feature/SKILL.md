---
name: angular-feature
description: Add or change an Angular feature (component + service + test) in the team's style.
---

# Angular feature

1. Find the feature folder that owns the screen (`src/app/features/<name>`). Create one if the architecture asks for a new screen.
2. Service: add the method calling the new endpoint, typed with the DTO from the architecture's API contract.
3. Component: standalone, signals for state, `@if`/`@for`, disable buttons while a request is pending, show errors from the problem details `detail` field.
4. Test: a `TestBed` test for the component's main behaviour and an `HttpTestingController` test for the service method.
5. Run `npm test -- --watch=false` and `npm run build` before committing.
