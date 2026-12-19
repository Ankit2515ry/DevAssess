# DevAssess: instructions for Claude

I am building DevAssess, a repository-based coding assessment platform (browser IDE, sandboxes, hidden-test grading), as Spring Boot microservices. It is my learning project. I want to understand every piece, and I test every step by hand before we move on.

## Where things are

- `docs/design/`: the full design. Start with `docs/design/README.md`. The build plan is `09_roadmap.md`; decisions are in `10_decisions.md`.
- `docs/PROGRESS.md`: the list of steps and the status of each one. **Read it at the start of every session.**
- `/mnt/c/Users/ankit/Desktop/JAVA_SPRING_BOOT/NOTES/leacture/` (outside this repo, read only): my lecture notes (32 parts). When a step uses a concept from them, tell me the file and section, for example `26_microservices.md §14`.
- `docs/log.md`: my learning log, with one short entry per finished step.
- `docs/HOW_TO_START.md`: how I work with you, and the prompts I use.

## How we work on a batch

I want to move fast: build a whole phase or half a phase at once, then I test it once by hand.

1. Say which steps from `docs/PROGRESS.md` are in the batch, which design sections apply, and a short plan. Wait for my OK once per batch, not per step. Make small choices yourself and list them at the end.
2. Build only that batch. Add tests: unit tests, plus Testcontainers integration tests for anything that touches PostgreSQL, Kafka, MongoDB, Valkey or S3.
3. Run the build and the tests yourself. Fix failures before you hand over.
4. Give me a **manual test script**:
   - the exact bash commands (I use Ubuntu on WSL2);
   - what I should see;
   - at least one failure case to try.

   Then stop and wait for my result.
5. When I say it works:
   - mark its steps done in `docs/PROGRESS.md`, with the date and short notes;
   - add an entry to `docs/log.md`;
   - suggest a commit message.

## Rules

- **Never run `git commit`, `git push`, or anything that rewrites git history. I commit myself.**
- Ask before destructive commands, such as deleting Docker volumes, `docker system prune`, or dropping a database.
- **Follow the design.**
  - If something in it is wrong, unclear or impossible, stop and tell me. Propose an ADR for `docs/design/10_decisions.md` instead of quietly doing something else.
  - If a change affects service names, ports, topics or APIs, update the design documents too.
- **No secrets in the repository** (passwords, keys, tokens, client secrets). Local values go in `.env` files that are listed in `.gitignore`. Never ask me to paste a secret into the chat.
- **Versions:** Java 25, Spring Boot 4.2.1, Spring Cloud 2026.0.1.
  - Use the versions Spring Boot manages (see "Versions" in `docs/design/README.md`).
  - Before adding any other dependency, check its latest stable version on Maven Central or npm.
  - Never guess an API: check the documentation or the jar.
- **Stay inside the current batch.** Put ideas for later under "Later" in `docs/PROGRESS.md`.
- **Explain new concepts briefly** when you use them. I know C++, so comparisons with C++ help.
- **Environment:** Ubuntu on WSL2 with Docker Engine. Local infrastructure runs from `dev/compose.yml` (design 07 §13).
