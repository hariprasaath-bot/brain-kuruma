---
id: spring-boot-standards
title: Spring Boot project standards
personas: [team-lead, architect, developer, devops, qa]
---

# Spring Boot project standards

| Topic | Standard |
|---|---|
| Java / Boot | Java 17+ (21 preferred), Spring Boot 3.x, Maven wrapper when present |
| Package layout | `com.<org>.<service>.{api,service,domain,repository,config}` |
| Build | `mvn -q verify` runs unit tests and JaCoCo; the boot jar is `target/<artifactId>-<version>.jar` |
| Health | `GET /actuator/health` must return `{"status":"UP"}` |
| Config | `application.yml`; secrets only from environment variables |
| Errors | `@RestControllerAdvice` returning `ProblemDetail` |
| Coverage | ≥ 70% line coverage (JaCoCo) |
| Local run | `java -jar target/<jar> --server.port=<port>` |
