# Handoff: current status

Written 2026-12-21. Branch `main`, last commit `444ca66`, clean working tree before the four context files (`AGENTS.md`, `GEMINI.md`, `docs/PROJECT_CONTEXT.md`, this file) were added. Update this file at the end of each work session.

## In one sentence
Phases 0, 1, 2 and 4 and batches 5A and 5B are done. **Batch 5C (AI tutor) is built and committed, but has never run with the real AI model.**

## Built and working
"By hand" means that the developer tested it and confirmed it.

| Part | State |
|---|---|
| Sign-in with GitHub, catalog, browser IDE, terminals, visible tests | by hand |
| Submit, hidden tests, results, recovery after a killed grader | by hand |
| Python Django and Node Express stacks | automated tests; a run by hand is not recorded in `log.md` |
| Preview, API tester, changes, one tab per session | by hand |
| Suspend and resume, operations page, loss of a host | only automated tests and a live run by Claude in a separate copy |
| Contests, ranking, bell, emails (5A) | by hand |
| Recording, replay, re-grading of one submission, audit log (5B) | by hand |
| "Grade all again", similar code in a contest, new ranking after a re-grade | automated tests; "Grade all again" also in a browser run by Claude |

**Last automated results (2026-12-20):**
- `./mvnw verify`: BUILD SUCCESS, 359 tests, 0 failed, 0 skipped.
- After that, `TutorService` and `TutorIT` changed once more. Only `ai-assistant-service` was tested again: 24 tests passed. The complete build has not run since.
- Frontend: 97 tests, type check and production build passed.

## In progress: batch 5C, the AI tutor
**Done:** `services/ai-assistant-service` (8087); read-only internal endpoints in assessment, challenge and workspace; gateway routes; the chat in the editor (`frontend/src/tutor/`); the chat in the review; ADR-036; `dev/ollama.sh`; a section in `dev/README.md`.

**Not done:**
- `zstd`, Ollama and the model are not installed (checked 2026-12-21). The download is about 4.3 GB: Ollama 0.40.25 (1,757 MB) and `qwen3:4b-instruct` (2,497 MB). **The developer was asked and has not agreed yet.**
- All tutor tests use a stand-in for Ollama. Unknown: quality of the hints, speed, use of the tools, and memory on the RTX 3050 (4 GB).
- The successful paths of `dev/ollama.sh` have never run, only its error messages.
- The chat has never been seen in a real browser.
- 5C is not marked done in `PROGRESS.md` and has no entry in `log.md`. Correct, because there was no manual test.

**Known weak point:** after **Stop**, the server notices only when it sends the next piece of text. Until then, a new question gets `409 STILL_ANSWERING`, and the partial answer can be missing until the chat is loaded again.

## Next steps, in order
1. Get the developer's OK for the download. They run `sudo apt install zstd` (it needs their password), then `dev/ollama.sh install`.
2. Try the real model: `dev/ollama.sh ask "What is a record in Java?"`, then `dev/ollama.sh status` to see whether it runs on the graphics card.
3. Restart with the new code: `./mvnw verify`, `dev/services.sh stop`, `dev/services.sh start`, `dev/services.sh start tutor`. This also starts the changed gateway, identity, assessment, challenge and workspace services and adds `AI_ASSISTANT_CLIENT_SECRET` to `dev/.env`.
4. Test in the browser:
   - hints with `todo-api-validation` (policy `HINTS`);
   - concepts without files with `orders-n-plus-one` (`CONCEPTS`);
   - no Tutor button with `ticket-booking-race` (`OFF`);
   - "write the whole solution": code must be cut after 5 lines;
   - **Stop**, and a question while Ollama is stopped;
   - the chat in a review (needs a timed session and `dev/services.sh start review`).
5. Adjust the prompts (`domain/Policy.java`) or the model options (`application.yml`) if the answers are weak.
6. Give the developer a manual test script and wait. After "it works": mark 5C done, add the log entry, suggest a commit message.
7. Then the parts of Phases 3 and 6 that work on the laptop (ADR-031). Propose a batch from [design/09_roadmap.md](design/09_roadmap.md) §4 and "Later" in [PROGRESS.md](PROGRESS.md). AWS comes last.

## Open questions
- Is the 4.3 GB download OK?
- If `qwen3:4b-instruct` is too weak or too slow: which other local model? A paid one is against "spend no money".
- Which local parts of Phases 3 and 6 come first? Not decided.
- UNVERIFIED: whether all published challenges in the developer's own database have the same `aiPolicy` as the files in `dev/challenges/`.

## How to verify that the project works
Run in the Ubuntu terminal from `~/code/DevAssess`. On 2026-12-21, no service and no container was running.

| Step | Command | Expected |
|---|---|---|
| 1 | `docker compose -f dev/compose.yml up -d --wait` | six containers, all healthy or running |
| 2 | `./mvnw verify` | `BUILD SUCCESS`, no failed tests |
| 3 | `cd frontend && npm ci && npm test && npm run build && cd ..` | 97 tests pass, the build succeeds |
| 4 | `dev/services.sh start` | "is ready on port ..." for 12 services; can take over a minute |
| 5 | `dev/services.sh status` | every line says `healthy` |
| 6 | second terminal: `cd ~/code/DevAssess/frontend && npm run dev` | Vite shows http://localhost:5173 |
| 7 | open http://localhost:5173 and sign in with GitHub | the catalog |
| 8 | open **Reject invalid todo items**, **Start practice**, **Run tests**, **Submit** | the editor opens, tests run, a score appears under **Results** |

If a challenge does not start, publish it first: `dev/challenge.sh images`, then `dev/challenge.sh publish all`.
Stop with `dev/services.sh stop`, then `docker compose -f dev/compose.yml down`. This keeps the PostgreSQL, MongoDB and S3 data. Do not add `-v`: it deletes the data.
