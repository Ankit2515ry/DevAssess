# Learning log

## 2026-12-19 · Step 0.1: tools inside Ubuntu
- **Built:** nothing in the repository. Checked Java 25, Node 26, Docker, Compose and Git inside WSL.
- **Learned:** `mvn` in Ubuntu was really the Windows copy under `/mnt/c`. The project uses its own Maven through `./mvnw`.
- **Watch out:** downloads from npm and `raw.githubusercontent.com` can be slow on this network.

## 2026-12-19 · Step 0.2: repository skeleton
- **Built:** the root `pom.xml`, the `platform/` and `services/` aggregators, the Maven wrapper, `.gitignore` and `.editorconfig`.
- **Learned:** a parent POM shares settings with its modules. A BOM is a list of library versions tested together, so modules don't repeat versions.
- **Failure case:** building a module that doesn't exist stops with "Could not find the selected project in the reactor".
