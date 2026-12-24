# How to start building DevAssess with Claude

This guide covers two things:

1. How to set up a new project folder containing the design.
2. How to build the project one small step at a time with Claude, testing each step yourself before moving on.

> **Only want to run the project?** (a new laptop, the GitHub link or a ZIP of the repo, daily start and stop): see [RUNNING_GUIDE.md](RUNNING_GUIDE.md). This guide is about building it.

The prompts in Part C are written to be pasted into Claude Code as they are. Replace anything in `<angle brackets>`.

---

## Part A · One-time setup (about 1–2 hours)

### A1. Install WSL2, Ubuntu and Docker

The project lives **inside Ubuntu (WSL2)**, not in a Windows folder, for two reasons:

- builds on the Linux file system are several times faster;
- parts of the project only work on Linux: Docker, tmux, gVisor and systemd.

Follow design 07 §13.1 (`07_infrastructure_and_deployment.md`):

1. In PowerShell as administrator, run `wsl --install -d Ubuntu-24.04`, then reboot.
2. Create `C:\Users\<you>\.wslconfig` with `memory=10GB`, then run `wsl --shutdown`.
3. Inside Ubuntu, install Docker Engine from Docker's apt repository.

Check that it works:

```bash
docker run --rm hello-world
docker compose version
```

If something fails here, ask Claude in your current Windows session for help, and paste the exact error.

### A2. Create the project folder and copy the design into it

Run this in the **Ubuntu** terminal. `/mnt/c/...` is how Ubuntu sees your Windows C: drive.

```bash
SRC=/mnt/c/Users/ankit/Desktop/JAVA_SPRING_BOOT
mkdir -p ~/code/DevAssess/docs/design ~/code/DevAssess/docs/NOTES
cp "$SRC"/PROJECT/*.md                         ~/code/DevAssess/docs/design/
cp -r "$SRC"/NOTES/leacture                    ~/code/DevAssess/docs/NOTES/
cp "$SRC"/PROJECT/starter-kit/CLAUDE.template.md ~/code/DevAssess/CLAUDE.md
cp "$SRC"/PROJECT/starter-kit/PROGRESS.md        ~/code/DevAssess/docs/PROGRESS.md
cp "$SRC"/PROJECT/starter-kit/HOW_TO_START.md    ~/code/DevAssess/docs/HOW_TO_START.md
touch ~/code/DevAssess/docs/log.md
cd ~/code/DevAssess
git init -b main
git add -A
git commit -m "Add design documents, notes and working instructions"
```

The result:

```
~/code/DevAssess/
├── CLAUDE.md              ← Claude reads this automatically in every session
└── docs/
    ├── design/            ← the 11 design files (README + 01–10)
    ├── NOTES/leacture/    ← your lecture notes; the design's links to them keep working
    ├── PROGRESS.md        ← the step list (Phase 0 is already broken down)
    ├── HOW_TO_START.md    ← this guide
    └── log.md             ← your learning log
```

From Windows Explorer, the folder is at `\\wsl.localhost\Ubuntu-24.04\home\<your-linux-user>\code\devassess`.

### A3. Open the folder with Claude Code

Choose one of these:

- **VS Code (recommended):**
  1. Install the **WSL** extension in VS Code on Windows.
  2. In the Ubuntu terminal, run `cd ~/code/DevAssess && code .`. VS Code reconnects "inside" WSL.
  3. Install the Claude Code extension there; VS Code offers "Install in WSL".
- **Terminal:** install Claude Code inside Ubuntu (see the official Claude Code setup page for the current install command), then run `cd ~/code/DevAssess && claude`.

Then paste prompt **C1** (Part C).

---

## Part B · The working loop (repeat for every step)

```
 ┌──────────────────────────────────────────────────────────────┐
 │ 1. You: "do the next step"                       (prompt C2) │
 │ 2. Claude: plan (files, design sections)  → you say OK       │
 │ 3. Claude: builds it, runs the tests, fixes failures         │
 │ 4. Claude: gives you a manual test script → STOPS            │
 │ 5. You: run the test script by hand                          │
 │      works?  → prompt C3 → Claude updates PROGRESS.md        │
 │                → YOU commit (git add -A; git commit -m ...)  │
 │      fails?  → prompt C4 with the exact error → back to 3    │
 │ 6. Optional: prompt C6 ("teach me what you built")           │
 └──────────────────────────────────────────────────────────────┘
```

Habits that keep this working:

- **One step at a time.** Never let Claude do steps 0.3 and 0.4 together. Small steps are easy to test, and easy to undo.
- **Commit after every step that works.** If the next step goes wrong, `git restore .` (or `git stash`) takes you back to the last good state.
- **Start a fresh session regularly:** at least at every new phase, and whenever answers get slow or confused. Your progress is in `docs/PROGRESS.md`, so nothing is lost. Use prompt **C5** to continue.
- **Always test one failure case,** not only the happy path: stop a service, send bad input, use a wrong cursor.
- **Ask "why?" whenever you don't understand something.** It is a learning project; understanding is the goal.
- **Never paste secrets into the chat:** GitHub OAuth secrets, AWS keys, API keys. Put them in `.env` yourself; Claude only needs the variable names.
- **AWS costs money (Phase 3 onwards).** Set AWS Budgets first, and destroy staging when you stop for the day (design 08 §9.1).
- If a step takes more than twice as long as planned, use the cut list in design 09 §7.

---

## Part C · Prompts

### C1 · The very first session

```
Hi! This is the first session of my DevAssess project.
Read CLAUDE.md, docs/design/README.md, docs/design/09_roadmap.md and docs/PROGRESS.md.
Don't write any code yet. Instead:
1. Summarize in about 5 lines what we are building and how we will work, so I can check that you understood.
2. Check the Phase 0 steps in docs/PROGRESS.md against the design. Tell me if any step is too big to build and test by hand in one sitting, or if something is missing.
3. List the sections of my notes I should re-read before Phase 0.
Then wait for my OK before starting step 0.1.
```

### C2 · Do the next step

```
Let's do the next step in docs/PROGRESS.md.
Follow the workflow in CLAUDE.md: show me the plan and wait for my OK, then build it, run the tests, and give me the manual test script.
```

### C3 · The step works

```
Step <0.3> works. This is what I saw:
<paste the important output>
Mark it done in docs/PROGRESS.md, add a short entry to docs/log.md, and give me a commit message.
```

Then commit it yourself:

```bash
git status                     # check what will be committed (no .env, no target/)
git add -A
git commit -m "<the message Claude suggested>"
```

### C4 · The step failed

```
Step <0.3> failed.
What I ran: <command or click>
What I expected: <...>
What happened: <paste the full error or log; attach a screenshot for UI problems>
Find the root cause first, and explain it to me in a few sentences before you change anything.
Then fix it, run the tests again, and give me the manual test again.
```

### C5 · Continue in a new session

```
We're continuing my DevAssess project in a new session.
Read CLAUDE.md and docs/PROGRESS.md. Tell me in a few lines what is done, what is in progress, and what the next step is.
Before we continue, check that the build and tests still pass (./mvnw verify) and that git status is clean.
```

### C6 · Teach me what you built

```
Before we move on, teach me step <1.4>:
- what each new file does,
- how one request flows through the code, step by step,
- which section of my notes covers each concept (file and §).
Then ask me 3 short questions to check that I understood.
```

### C7 · Review a phase before closing it

```
Phase <1> is almost done. Review all the code of this phase for bugs, security problems, missing tests,
and places where the code differs from docs/design.
List the findings first, most serious first. Don't change anything until I choose what to fix.
```

### C8 · Check the phase's acceptance criteria

```
Let's close Phase <1>. Turn its acceptance criteria from docs/design/09_roadmap.md §4 into a demo checklist
I can run by hand, with exact commands and the expected results. I'll run it and report back.
```

### C9 · Plan the next phase

```
Phase <1> is done. Break Phase <2> into small steps in docs/PROGRESS.md, in the same format as Phase 0
(goal, design sections, build, manual test). Each step must be something I can build and test in one sitting.
Also list the notes I should re-read first (from the "Notes to re-read" line in 09 §4). Wait for my OK.
```

### C10 · I want to change the design

```
I want to change <what> because <why>.
Check what in docs/design this affects, write a short ADR proposal (context, decision, consequences, alternatives),
and wait for my decision before changing any code.
```

### C11 · We are going in circles

```
We've tried to fix this several times and it still fails. Stop changing code.
Write down what we know: the symptoms, what we tried, and what changed.
Then give me 2–3 possible causes, and a small experiment to test each one.
```

---

## Part D · Your manual-testing toolbox

| To check | Command or place |
|---|---|
| Which containers run | `docker compose -f dev/compose.yml ps` |
| A container's logs | `docker compose -f dev/compose.yml logs -f <service>` |
| An API | `curl -s localhost:8080/api/v1/challenges \| jq` (install with `sudo apt install jq`) |
| The database | `docker compose -f dev/compose.yml exec postgres psql -U postgres` then `\l`, `\c <db>`, `\dt` |
| Kafka messages | `docker compose -f dev/compose.yml exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic <topic> --from-beginning` |
| Registered services | Eureka dashboard: http://localhost:8761 |
| API documentation | Swagger UI of the service (Claude gives you the URL) |
| Emails sent | Mailpit: http://localhost:8025 |
| The browser side | DevTools (F12): **Network** for requests and status codes, **Console** for errors |
| A service's health | `curl -s localhost:<port>/actuator/health` |

A step is only done when:

- the automated tests pass;
- your manual test works;
- one failure case behaves sensibly;
- you understand what was built.

That is the Definition of Done from design 09 §8, in short.
