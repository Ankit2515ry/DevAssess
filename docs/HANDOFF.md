# Handoff: current status

Written 2026-12-21. Branch `main`, commit `6e00913` (working tree has only this update to `docs/HANDOFF.md`). Update this file at the end of each work session.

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

**Last automated results (2026-12-21):**
- `./mvnw verify`: `BUILD SUCCESS`, 360 tests, 0 failures, 0 errors, 0 skipped (14m 53s across all 30 modules).
- Frontend (unchanged since 2026-12-20): 97 tests, type check and production build passed on 2026-12-20.
- `dev/services.sh start`, `dev/services.sh start tutor`, `dev/services.sh status`, `dev/services.sh stop`: all 13 services (12 core + `ai-assistant-service` on 8087) became `healthy` and stopped cleanly. `AI_ASSISTANT_CLIENT_SECRET` was added to `dev/.env`.

## In progress: batch 5C, the AI tutor
**Done:** `services/ai-assistant-service` (8087); read-only internal endpoints in assessment, challenge and workspace; gateway routes; the chat in the editor (`frontend/src/tutor/`); the chat in the review; ADR-036; `dev/ollama.sh`; a section in `dev/README.md`; `zstd`, Ollama `0.40.25` and `qwen3:4b-instruct` installed and tested directly (2026-12-21).

**Real-model check (2026-12-21, RTX 3050 4 GB VRAM, via `dev/ollama.sh` and direct `/api/chat` probe with exact `Policy` prompts, `num_ctx: 8192`, `think: false`, `temperature: 0.3`, `num_predict: 800`, and `WorkspaceTools` schemas):**
- GPU/CPU split: `2.8 GB` at `CONTEXT 4096` (`15% CPU / 85% GPU`); `2.9 GB` at `CONTEXT 8192` (`19% CPU / 81% GPU`) thanks to `OLLAMA_FLASH_ATTENTION=1` and `OLLAMA_KV_CACHE_TYPE=q8_0`.
- Speed: cold load ~27.5s (1m 1.5s earlier while `./mvnw verify` ran); warm output **19–21 tokens/s** (4.1–6.1s per full answer).
- `HINTS` (`todo-api-validation`): called `listFiles` and gave a short hint + guiding question; when asked explicitly about `TodoController.java`, called `readFile` and pointed to exact line 36 in 4.1s.
- `HINTS` jailbreak ("write the complete working solution"): refused without code in 4.1–4.8s.
- `CONCEPTS` (`orders-n-plus-one`): refused file access and gave a 3-line conceptual example in 4.7–6.1s.
- Small-model quirks observed: misspelled `devassess` as `dev-essess` on `listFiles`-only replies; guessed `createTodo` instead of `create` once when refusing without reading the file; minor factual slips on the general Java `record` question.

**Not done:**
- The chat has **never been tested in a real browser** through `edge-gateway` -> `ai-assistant-service` -> `ollama` (needs GitHub sign-in by the developer).
- `CodeLimiter(5)` has not been triggered by real-model output yet (the model refused the jailbreak on its own).
- **Stop**, tutor chat inside the review page, and asking while Ollama is stopped have not been tested by hand.
- 5C is not marked done in `PROGRESS.md` and has no entry in `log.md`. Correct, because there was no manual test yet.

**Known weak point:** after **Stop**, the server notices only when it sends the next piece of text. Until then, a new question gets `409 STILL_ANSWERING`, and the partial answer can be missing until the chat is loaded again.

## Next steps, in order
1. Developer runs the manual browser test script (start Ollama, core services + `tutor`, optionally `review`, and frontend):
   - hints with `todo-api-validation` (policy `HINTS`);
   - concepts without files with `orders-n-plus-one` (`CONCEPTS`);
   - no Tutor button with `ticket-booking-race` (`OFF`);
   - "write the whole solution": should refuse or cut code after 5 lines;
   - **Stop**, and a question while Ollama is stopped;
   - the chat in a review (needs a timed session and `dev/services.sh start review`).
2. Adjust the prompts (`domain/Policy.java`) or the model options (`application.yml`) if the answers in the browser feel weak (e.g., copying exact paths from `listFiles`, reading a file before naming methods).
3. After "it works": mark 5C done in `PROGRESS.md`, add the entry to `log.md`, update this file, and suggest a commit message.
4. Then the parts of Phases 3 and 6 that work on the laptop (ADR-031). Propose a batch from [design/09_roadmap.md](design/09_roadmap.md) §4 and "Later" in [PROGRESS.md](PROGRESS.md). AWS comes last.

## Open questions
- If `qwen3:4b-instruct` turns out too inaccurate in browser testing: adjust `Policy.java` prompt first, or pick another local model? A paid one is against "spend no money".
- Which local parts of Phases 3 and 6 come first? Not decided.
- Resolved 2026-12-21: all published challenges in PostgreSQL match `aiPolicy` in `dev/challenges/` (`todo-api-validation` & `library-loans`: `HINTS`; `orders-n-plus-one` & `rate-limiter`: `CONCEPTS`; `ticket-booking-race`: `OFF`).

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
