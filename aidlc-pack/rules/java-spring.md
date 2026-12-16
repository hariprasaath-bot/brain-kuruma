---
id: java-spring
title: Java and Spring Boot conventions
applies: globs
globs: ["**/*.java", "**/pom.xml", "**/application*.yml", "**/application*.properties"]
---

- Java 17+ and Spring Boot 3. Constructor injection only, no field `@Autowired`.
- Layers: `controller` (HTTP only) → `service` (business rules, transactions) → `repository`. Controllers never call repositories directly.
- DTOs are Java `record`s. Never expose JPA entities from controllers.
- Validate input with `jakarta.validation` annotations and `@Valid`. Return problem details (`ProblemDetail`) from a `@RestControllerAdvice` for errors.
- REST: plural nouns, `GET /orders/{id}`, `POST /orders`, `POST /orders/{id}/cancel` for state changes that are not CRUD. 201 + `Location` for creates, 404 for missing, 409 for invalid state transitions.
- Tests: JUnit 5 + AssertJ. `@WebMvcTest` for controllers, plain unit tests for services, `@SpringBootTest` only for a happy-path smoke test.
- Logging with SLF4J, parameterised messages, no `System.out`.
- Keep coverage at or above the team threshold (70% lines, JaCoCo).
