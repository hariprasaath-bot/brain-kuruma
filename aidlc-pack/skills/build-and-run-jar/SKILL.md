---
name: build-and-run-jar
description: Build a Spring Boot jar from the reviewed branch and hand it to the Factory CLI to start as UAT.
---

# Build and run the jar (UAT on this machine)

```bash
cd repos/<name>
git log -1 --oneline                 # record the commit you deploy
mvn -q -DskipTests package
ls target/*.jar                      # pick the boot jar
```

Then write `aidlc-docs/{key}/uat-deploy/deploy-request.json`:

```json
{ "repo": "<name>", "jar": "repos/<name>/target/<artifact>-<version>.jar", "healthPath": "/actuator/health" }
```

The Factory CLI (not you) copies the jar to the deployments folder, starts it with `java -jar` on a free port, waits for the health path to answer 200, and appends the URL to `deployment.md`. Do not run `java -jar` yourself: the workspace is deleted after the run.
