# Antigravity instructions for DevAssess

1. Read `AGENTS.md` first. It has the commands, conventions and rules.
2. Read `docs/HANDOFF.md` before you start any task. For architecture, use `docs/PROJECT_CONTEXT.md`; open `docs/design/` only for the sections you need.
3. Before a change in several files, write a short plan and wait for the developer's OK. One OK covers the whole batch.
4. Keep changes small. After each step, run the smallest useful check (one test class, `npm run typecheck`), and the full checks at the end.
5. Never commit or push. Suggest a commit message; the developer commits.
6. Never print, copy or ask for values from `dev/.env` or `dev/.secrets/`. Variable names are fine.
7. Ask before installs, large downloads, deleting data, Docker volumes, or stopping something you did not start.
8. Check your work in the running app when the UI changed, but let the developer do the GitHub sign-in.
9. If a fact is not in the code or documents, say so. Do not guess APIs or versions.
10. At the end of each work session, update `docs/HANDOFF.md`: what works, what is half-done, what was really tested and how, the next step. After a confirmed manual test, also update `docs/PROGRESS.md` and `docs/log.md`.

`CLAUDE.md` holds the developer's original working rules. They still apply.
