---
id: security
title: Security basics
applies: always
---

- Do not read, print or copy `.env` files, keystores, `*.pem`, or credentials in `application-*.yml` beyond noting that they exist.
- New endpoints must state who may call them. If the existing app uses Spring Security, follow its pattern; do not open endpoints with `permitAll()` unless the architecture says so.
- Validate and bound every input. No string-built SQL or JPQL.
- Do not add dependencies with known critical vulnerabilities; prefer what the project already uses.
