---
name: coverage-check
description: Read the JaCoCo report and decide whether line coverage meets the threshold.
---

# Coverage check

1. In `repos/<name>`, if `target/site/jacoco/jacoco.csv` does not exist, run `mvn -q verify`.
2. `jacoco.csv` columns: GROUP, PACKAGE, CLASS, INSTRUCTION_MISSED, INSTRUCTION_COVERED, BRANCH_MISSED, BRANCH_COVERED, LINE_MISSED, LINE_COVERED, …
3. Line coverage = sum(LINE_COVERED) / (sum(LINE_MISSED) + sum(LINE_COVERED)).
4. Threshold: 70%. Below it the verdict is RED.
5. In `qa-report.md` show overall line and branch coverage and the 3 least covered classes that the feature touched.
