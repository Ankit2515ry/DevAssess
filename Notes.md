# DevAssess — Step-by-Step Learning Notes (From Zero)

> We learn DevAssess by **following one real user from the very first click to the end**.
> On each step, we only introduce the **exact screens, services, protocols, data stores, security checks, and tech stack** used in that step. No overwhelming dumps upfront, and every fact is verified against real code in this repository.

---

## Learning Roadmap (User Journey Order)

- [x] **Step 1 · Landing & Login Page** — Opening `http://localhost:5173`, clicking **Sign in with GitHub**, what happens behind the scenes (HTTP, OAuth2, BFF cookie, CSRF, Valkey, PostgreSQL), and how to find your `USER_ID` to become `ADMIN`
- [x] **Step 2 · Home Page (Challenge Catalog)** — What loads right after login, filters, cursor pagination ("Load more"), header menu, notification bell, and `challenge-service`
- [x] **Step 3 · Challenge Detail Page** — Opening a challenge, reading the ticket, choosing Practice vs Timed mode, and clicking **Start**
- [ ] **Step 4 · Starting the Workspace (Creating the Docker Sandbox)** — How `assessment-service`, Outbox, Kafka, `workspace-service`, and `sandbox-node-agent` spin up a container
- [ ] **Step 5 · Coding Inside the Browser IDE** — File editor (Monaco + `ETag`), real terminal (`stream-gateway`, WebSocket, `tmux`, one-time ticket), visible tests, live preview (`preview-proxy` subdomain tunnel), autosave, suspend/resume, two-tab lock
- [ ] **Step 6 · Asking the AI Tutor** — `ai-assistant-service`, Spring AI, local Ollama (`qwen3:4b-instruct`), `Policy`, `CodeLimiter`, read-only `WorkspaceTools`
- [ ] **Step 7 · Clicking Submit & Seeing Your Score** — `submission-service` saga, S3 snapshot, Kafka share groups, `grader-worker`, clean-room anti-cheat grading, canaries, black-box HTTP tests, SSE live results
- [ ] **Step 8 · Contests, Leaderboard & Notifications** — Joining a contest, submitting, live rankings (Valkey sorted sets vs PostgreSQL truth), freeze, final standings, bell SSE + Mailpit email
- [ ] **Step 9 · Admin Pages** — Operations (`/admin`), creating a contest, session replay + signals + diffs + tutor transcript (`activity-service`, MongoDB buckets), re-grading with new grader revisions, append-only `audit_log`
- [ ] **Step 10 · Privacy (Export & Delete Account)** — Downloading your data and deleting an account across multiple services
- [ ] **Step 11 · Behind the Scenes & Interview Mastery** — Maven/BOM/`platform/` shared libraries, circuit breakers & rate limits, observability (Prometheus/SLO/Grafana/Loki/Tempo), security drills (`escape-suite.sh`, `backup-drill.sh`, `-Psbom`), "what broke and how we fixed it", and interview Q&A bank

---

## Step 1 · Landing & Login Page (Starting From Zero)

### What you see as a user
You open **`http://localhost:5173`** in your browser.
Because you are not signed in yet, you see a simple welcome page:
- Heading: *"Solve real tickets in real repositories"*
- Text: *"Sign in to see the challenges."*
- One button: **Sign in with GitHub**

*(If something went wrong during login, the URL becomes `/?signin=failed` and the page shows a red alert: "The sign-in did not work. Please try again.")*

---

### What actually happens behind the scenes (step by step)

#### 1. The browser loads the React page (`:5173`)
- **Tech used here:**
  - **React** — builds the UI components (`SignInPage.tsx`, `App.tsx`).
  - **Vite** — serves the app locally on port `5173` **and** acts as a local **proxy** ([frontend/vite.config.ts](file:///home/ankit/code/DevAssess/frontend/vite.config.ts#L6-L16)). When the browser asks `http://localhost:5173/api/...`, `/oauth2/...`, `/login/oauth2/...`, or `/logout`, Vite silently forwards that HTTP request to `edge-gateway` on `http://localhost:8080`.
  - **Why use the proxy?** So the browser thinks the frontend and backend live at the **same address** (`localhost:5173`), which makes cookies work cleanly without cross-origin errors (just like production).

#### 2. The app checks "Is someone already signed in?"
- **What happens:** Right when `App.tsx` loads, it calls `useUser()` ([frontend/src/auth/user.ts](file:///home/ankit/code/DevAssess/frontend/src/auth/user.ts#L18-L31)), which sends a normal **HTTP `GET /api/v1/me`** request using `fetch()`.
- **Tech used here:** **[TanStack Query](https://tanstack.com/query/latest)** (formerly known as React Query) is an asynchronous state management and data-fetching library for web applications. It runs this request and tracks its state (`isPending` → "Loading…", `isError` → error box, `data === null` → show Sign-in page, `data` present → show app).
- **Where the request goes:** Browser → Vite proxy → **`edge-gateway` (`:8080`)**.
- **What comes back:** Because you have no session cookie yet, `edge-gateway` responds with **HTTP `401 Unauthorized`** (not a redirect to a login HTML page, because JavaScript `fetch()` handles `401` cleanly).
- `useUser()` catches `401`, returns `null`, and React renders [SignInPage.tsx](file:///home/ankit/code/DevAssess/frontend/src/auth/SignInPage.tsx#L4-L22).

*(If `edge-gateway` is stopped, `fetch()` gets an error instead of `401`, and the page shows "DevAssess is not available" with a Retry button.)*

#### 3. You click "Sign in with GitHub"
- Notice in [user.ts](file:///home/ankit/code/DevAssess/frontend/src/auth/user.ts#L15-L16) that the button is a **normal HTML `<a>` link** to **`/oauth2/authorization/rj`**, not a React Router link—because the server is going to reply with HTTP redirects!
- **Protocol used:** **HTTP + OAuth2 (Authorization Code flow with PKCE)**.
  - **Why OAuth2?** DevAssess stores **no passwords** at all. We let GitHub prove who you are. No password database means no password leaks, no password-reset flows, and no credential-stuffing attacks.
- **Exact sequence of redirects:**
  1. **Browser → `edge-gateway` (`:8080`):** `GET /oauth2/authorization/rj`.
  2. **`edge-gateway` → `identity-service` (`:9000`):** Redirects your browser to `identity-service`'s `/oauth2/authorize` endpoint, carrying a **PKCE challenge**. **PKCE** (pronounced "pixy"), which stands for *Proof Key for Code Exchange*, is a security extension to the [OAuth 2.0](https://oauth.net/2/pkce/) Authorization Code flow defined in [RFC 7636](https://datatracker.ietf.org/doc/html/rfc7636). It prevents attackers from intercepting an authorization code and exchanging it for an access token.
  3. **`identity-service` → GitHub:** Since you aren't signed in at `identity-service` yet, it redirects your browser to **GitHub's OAuth2 page** asking for `read:user,user:email`.
  4. **You approve on GitHub → back to `identity-service`:** GitHub redirects back with a temporary code. `identity-service` asks GitHub server-to-server for your profile (your stable numeric GitHub ID, name, email, avatar).
  5. **`identity-service` saves you in PostgreSQL (`identity` database):**
     - Creates or updates your row in `users` ([V1__create_users.sql](file:///home/ankit/code/DevAssess/services/identity-service/src/main/resources/db/migration/V1__create_users.sql#L3-L21)).
     - Links your GitHub numeric ID (not your email, because emails can change!) in `user_identities`.
     - Gives you the default role (`CANDIDATE`) in `user_roles`.
     - Writes a `SIGN_IN` entry into `audit_log` (permanent record).
  6. **`identity-service` → `edge-gateway`:** Sends a short-lived **authorization code** (valid for **1 minute**) back to `/login/oauth2/code/rj`, and immediately destroys its own temporary login cookie (`RJAUTH`) so signing out later truly signs you out ([identity SecurityConfig.java](file:///home/ankit/code/DevAssess/services/identity-service/src/main/java/dev/devassess/identity/config/SecurityConfig.java#L127-L137)).
  7. **`edge-gateway` ↔ `identity-service` (behind the scenes, server-to-server HTTP POST `/oauth2/token`):** `edge-gateway` trades the 1-minute code + its PKCE secret + `GATEWAY_CLIENT_SECRET` for **two tokens**:
     - **Access token (JWT):** valid for **10 minutes** (signed with an RSA private key inside `identity-service`; contains your user ID and `roles`).
     - **Refresh token:** valid for **8 hours**, single-use (used to quietly get a new access token when the 10-minute one expires).
  8. **`edge-gateway` stores those tokens in Valkey (in-memory store):** Never in the browser! They live under session namespace `rj:sessions` with an 8-hour timeout.
  9. **`edge-gateway` → Browser:** Redirects to `/` and sets **two cookies**:
     - **`RJSESSION`** (`HttpOnly`, `Secure`, `SameSite=Lax`): Just a random session ID. Because it is `HttpOnly`, browser JavaScript **cannot read it**—so even a malicious script on the page cannot steal your tokens!
     - **`XSRF-TOKEN`** (readable by JavaScript): Used for **CSRF protection**—on every `POST`/`PUT`/`DELETE`, our frontend copies this value into the HTTP header `X-XSRF-TOKEN`. Another website can trick the browser into sending cookies, *but* cannot read our cookie to copy it into that header.

#### 4. The browser reloads `/` and calls `GET /api/v1/me` again
- This time the browser sends the `RJSESSION` cookie.
- `edge-gateway` looks up the session in **Valkey**, pulls out your **10-minute JWT**, **removes** the browser's `Cookie` and `Authorization` headers, attaches `Authorization: Bearer <jwt>`, and forwards `GET /api/v1/me` to **`identity-service`** ([MeController.java](file:///home/ankit/code/DevAssess/services/identity-service/src/main/java/dev/devassess/identity/api/MeController.java#L48-L53)).
- `identity-service` verifies the JWT signature using the public key, loads your user record, and returns JSON:
  ```json
  { "id": "...", "displayName": "...", "email": "...", "avatarUrl": "...", "roles": ["CANDIDATE"] }
  ```
- React now knows you are signed in and switches from `SignInPage` to the main app!

---

### Only the Tech Stack Used in Step 1
| Tool | What it did in Step 1 |
|---|---|
| **React + Vite (proxy)** | Showed the Login page and forwarded `/api` & `/oauth2` from `:5173` to `:8080` |
| **TanStack Query** | Sent `GET /api/v1/me` and switched UI based on `401` vs `200` |
| **HTTP + OAuth2 (PKCE)** | Handled the redirects with GitHub without storing passwords |
| **`edge-gateway` (Spring Cloud Gateway)** | Single front door; runs the login (BFF), saves tokens in Valkey, sets `RJSESSION` & `XSRF-TOKEN` cookies, attaches JWT to API calls |
| **`identity-service` (Spring Authorization Server)** | Talks to GitHub, saves users/roles, issues signed RSA JWTs + refresh tokens |
| **Valkey** | Stores logged-in sessions (`rj:sessions`) and tokens safely on the server side |
| **PostgreSQL (`identity` DB)** | Permanently stores `users`, `user_identities`, `user_roles`, active tokens, and `audit_log` |

---

### How to Find Your `USER_ID` & Become `ADMIN`
Once you sign in **at least once** (so your user row exists in PostgreSQL), run these commands in Ubuntu from the repo root:

```bash
# Step 1: Run with NO arguments to print ALL users, their USER_ID (UUID), and current roles
dev/make-admin.sh
```
Example output:
```text
 0195a3f2-....-.... | ankit | CANDIDATE
```
Copy that UUID from the first column, then run:
```bash
# Step 2: Give that user the ADMIN role
dev/make-admin.sh 0195a3f2-....-....
```
**Then sign out and sign back in** on the browser! Why? Because your roles (`["CANDIDATE"]` vs `["CANDIDATE", "ADMIN"]`) are baked into your JWT—signing out and in gives you a fresh JWT containing `ADMIN`.

*(You can also remove it later with `dev/make-admin.sh USER_ID remove`. Note: there are **no** scripts or endpoints for `AUTHOR`, `REVIEWER`, or `ORG_ADMIN`—only `CANDIDATE` and `ADMIN` exist in the running code today.)*

---

### How Signing Out Works
Clicking **Sign out** calls `POST /logout` with the `X-XSRF-TOKEN` header ([user.ts](file:///home/ankit/code/DevAssess/frontend/src/auth/user.ts#L33-L38)).
`edge-gateway` first tells `identity-service` (`/oauth2/revoke`) to cancel your refresh token, then deletes your session from Valkey. The old `RJSESSION` cookie immediately stops working (`401`).

---

### Quick Failure Checks for Step 1
- Open `/api/v1/me` without signing in → **`401 Unauthorized`**.
- Send `POST /logout` without `X-XSRF-TOKEN` header → **`403 Forbidden`** (CSRF blocked).
- Use an old cookie after signing out → **`401 Unauthorized`**.
- Cancel GitHub login → redirected to `/?signin=failed` with error message.

---

## Step 2 · Home Page (Challenge Catalog)

### What you see right after logging in
The moment `GET /api/v1/me` succeeds, `App.tsx` renders the top navigation bar and the **Challenges** page (`/`):
- **Header bar** ([App.tsx](file:///home/ankit/code/DevAssess/frontend/src/App.tsx#L36-L47), [UserMenu.tsx](file:///home/ankit/code/DevAssess/frontend/src/auth/UserMenu.tsx#L16-L27)):
  - Links: **DevAssess** (`/`), **Challenges** (`/`), **Contests** (`/contests`)
  - Right side (`UserMenu`): **Notification bell** (connects later to `notification-service`), **Privacy** (`/privacy`), **Administration** (`/admin` — shown *only* if `roles` includes `ADMIN`), your **display name**, and **Sign out**.
- **Main page** ([CatalogPage.tsx](file:///home/ankit/code/DevAssess/frontend/src/catalog/CatalogPage.tsx#L36-L90)):
  - Heading: **Challenges**
  - **Filters:** Stack dropdown (`Java Spring`, `Python Django`, `Node Express`), Difficulty dropdown (`Easy`, `Medium`, `Hard`), and removable tag chips when you click a tag.
  - **List of challenge cards:** Title (links to `/challenges/:slug`), difficulty badge, supported stacks, time limit in minutes, and clickable tag buttons.
  - **Load more** button at the bottom when more challenges exist.

---

### What actually happens behind the scenes (step by step)

#### 1. Browser keeps filters inside the URL
- When you pick `Stack = Java Spring` or click a tag like `validation`, [CatalogPage.tsx](file:///home/ankit/code/DevAssess/frontend/src/catalog/CatalogPage.tsx#L7-L24) updates the **URL query string** using React Router's `useSearchParams()`, e.g.:
  `http://localhost:5173/?stack=java-spring-maven&difficulty=EASY`
- **Why keep filters in the URL?** If you refresh the page or copy-paste the link to a friend, the exact same filtered list loads automatically.

#### 2. Frontend calls `GET /api/v1/challenges`
- [CatalogPage.tsx](file:///home/ankit/code/DevAssess/frontend/src/catalog/CatalogPage.tsx#L27-L33) uses TanStack Query's **`useInfiniteQuery`** with `queryKey: ['challenges', filter]`.
  - Every time `filter` changes, TanStack Query treats it as a **brand-new cache key** and fetches a fresh list from page 1.
  - When you click **Load more**, it calls `fetchNextPage()`, passing the previous page's `nextCursor`.
- [frontend/src/catalog/api.ts](file:///home/ankit/code/DevAssess/frontend/src/catalog/api.ts#L31-L44) builds:
  `GET /api/v1/challenges?limit=3&stack=...&difficulty=...&tag=...&cursor=...`
  *(Note: `PAGE_SIZE = 3` is intentionally small so the example seed challenges span multiple pages for testing!)*

#### 3. Request travels through `edge-gateway` → `challenge-service`
1. Browser sends `GET /api/v1/challenges?...` with the **`RJSESSION`** cookie.
2. **Vite proxy (`:5173`)** forwards it to **`edge-gateway` (`:8080`)**.
3. **`edge-gateway`** checks the session in Valkey, strips the cookie, injects `Authorization: Bearer <jwt>`, checks the **rate limiter** (20 req/s general), wraps the call in a **circuit breaker**, and asks **Eureka (`discovery-server :8761`)** where **`challenge-service` (`:8081`)** is running (`lb://challenge-service`).
   - *Why Eureka?* So `edge-gateway` never hardcodes `challenge-service`'s IP/port—if a service restarts or moves, Eureka tells the gateway where it is.
4. **`challenge-service`** checks the JWT signature locally (using `identity-service`'s public key), confirms the caller has authority `USER`, and runs [ChallengeController.list()](file:///home/ankit/code/DevAssess/services/challenge-service/src/main/java/dev/devassess/challenge/api/ChallengeController.java#L65-L80).

#### 4. How `challenge-service` queries PostgreSQL (`challenge` DB)
- `challenge-service` is the **only** service that uses **Spring Data JPA / Hibernate** (because its catalog tables are straightforward relational data).
- Only **published** challenges and their **current published version** are returned ([JpaChallengeCatalog.java](file:///home/ankit/code/DevAssess/services/challenge-service/src/main/java/dev/devassess/challenge/infra/persistence/JpaChallengeCatalog.java#L37-L42))—draft challenges never leak to candidates!
- **Cursor pagination (why NOT `OFFSET 3` / `LIMIT 3`?):**
  - Classic page-number pagination (`OFFSET`) can show **duplicate** or **skipped** items if a new challenge is published while a user is scrolling.
  - Instead, DevAssess uses **UUIDv7** primary keys (UUIDs that start with a timestamp, so newer challenges always have larger IDs).
  - The query sorts `ORDER BY c.id DESC` and filters `AND c.id < :before` using the decoded cursor from the last item you already saw!
  - Even better: [CatalogService.list()](file:///home/ankit/code/DevAssess/services/challenge-service/src/main/java/dev/devassess/challenge/app/CatalogService.java#L30-L37) asks the database for **`limit + 1`** rows (e.g., 4 rows when `limit = 3`). If 4 rows come back, it returns the first 3 and sets `nextCursor` to the 3rd row's encoded ID. If ≤3 come back, `nextCursor` is `null` (no more pages!). This avoids running an extra slow `COUNT(*)` query.
- **SQL injection safety:** Only fixed query fragments are appended in `JpaChallengeCatalog.java`—all filter values (`stack`, `difficulty`, `tag`, `before`) are passed as **bound parameters** (`:stack`, `:tag`, etc.), never concatenated into the SQL string.
- **PostgreSQL `text[]` array operator (`@>`):** Filtering by tag uses PostgreSQL's native array-contains operator (`tags @> array[cast(:tag as text)]`) so it can use a database index. The explicit `cast(... as text)` is needed because Hibernate otherwise sends `varchar`, which PostgreSQL refuses to compare against `text[]`.

#### 5. What `Sign out` also does in the UI
In [UserMenu.tsx](file:///home/ankit/code/DevAssess/frontend/src/auth/UserMenu.tsx#L8-L15), when you sign out, TanStack Query **wipes all cached data** (challenges, sessions, etc.) and sets `USER_KEY` to `null`—so a different user signing in on the same browser never briefly sees the previous user's cached screens.

---

### Only the New Tech / Concepts Added in Step 2
| Tool / Concept | What it did in Step 2 |
|---|---|
| **React Router (`useSearchParams`)** | **[React Router](https://reactrouter.com/)** is like a traffic controller for your React app that matches the browser's URL to the right screen without reloading the page. Normally, clicking a link forces the browser to ask a server for a brand-new HTML file, causing a blank white flash. Instead, React Router intercepts the click, updates the address bar, and instantly swaps out just the components that need to change—allowing your React app to feel like a fast, seamless multi-page website while actually running on a single page. `useSearchParams` stores `stack`, `difficulty`, and `tag` filters in the URL so filtered views are shareable & reload-safe |
| **TanStack Query (`useInfiniteQuery`)** | Caches each filter combination separately and appends pages cleanly when clicking **Load more** |
| **Eureka (`discovery-server :8761`)** | Service registry (like a live phonebook for microservices). Each service announces its name, host, and port when it starts; `edge-gateway` asks Eureka where `challenge-service` is running (`lb://challenge-service`) instead of hardcoding IP addresses or ports. If a service moves or restarts on a new address, Eureka updates it automatically |
| **`challenge-service` (`:8081`)** | Owns the `challenge` catalog database (published challenges, versions, stacks, tags) |
| **Spring Data JPA / Hibernate** | Maps Java entity classes to PostgreSQL tables inside `challenge-service` |
| **Flyway** | Runs versioned SQL migrations (`V1__...`, `V2__...`) automatically at startup, plus example seed data (`R__example_challenges.sql`) in `dev`/`local` profiles |
| **PostgreSQL (`challenge` DB)** | Stores challenges, versions, stack profiles, and `text[]` tags (separate DB + user from `identity`) |
| **UUIDv7 Cursor Pagination (`limit + 1`)** | Pages newest-first without duplicates, skipped items, or extra `COUNT(*)` queries |
| **Validation (`@Min`, `@Max`) & Swagger/OpenAPI** | `limit` must be 1–100; `@Tag`/`@Operation` annotations automatically generate API docs |

---

### Security & Failure Checks for Step 2
- Broken/garbage `cursor` query param → **`400 Bad Request`** (Problem Details JSON with `traceId`).
- `limit=0` or `limit=500` → **`400 Bad Request`** (rejected by `@Min(1) @Max(100)`).
- Unpublished / draft challenge → **hidden from list**, and direct lookup returns **`404 Not Found`**.
- `challenge-service` stopped → `edge-gateway` returns **`503 Service Unavailable`** (Problem Details, no stack trace), and React shows `ErrorBox` with a **Try again** button.
- Calling `/api/v1/challenges` without signing in → **`401 Unauthorized`** (only signed-in users see the catalog).
- Note on the **Notification Bell** in the header: it connects to `notification-service` (optional, port `8088`). If `notification-service` isn't running, the catalog page **still works completely**—we'll cover the bell in detail in Step 8!

### Quick Clarifications (Step 1 & 2)
- **What is the use of the `RJSESSION` cookie?**
  Think of `RJSESSION` as a **coat-check ticket number**. After you sign in with GitHub, `edge-gateway` locks your real secrets (the 10-minute access JWT and 8-hour refresh token) inside **Valkey** on the server and hands your browser only a random ID in the `RJSESSION` cookie. On every API request, the browser automatically shows that ticket; `edge-gateway` looks it up in Valkey, finds your real JWT, and attaches it to the backend request. Because `RJSESSION` is `HttpOnly`, JavaScript in the browser can never read it—so even a malicious script cannot steal your tokens.
- **What is the use of Eureka (`discovery-server :8761`)?**
  Eureka is a **live phonebook** for all microservices. Instead of hardcoding `http://localhost:8081` inside `edge-gateway` (which breaks the moment a service runs on a different server, port, or multiple copies), every service registers itself with Eureka on startup (`name → host:port`). When `edge-gateway` routes to `lb://challenge-service`, it asks Eureka for the live address (and load-balances if multiple copies exist).

---

## Step 3 · Challenge Detail Page

### What you see when you click a challenge
Clicking a challenge card opens **`/challenges/:slug`** ([ChallengePage.tsx](file:///home/ankit/code/DevAssess/frontend/src/catalog/ChallengePage.tsx#L19-L163)). You see:
- Back link: **All challenges** (`/`)
- Title + summary line: difficulty, time limit in timed mode, and **AI policy** (`OFF`, `CONCEPTS`, `HINTS`, or `FULL`)
- Action buttons:
  - If you already have an open practice/timed session for this challenge → **Continue your session** button.
  - Otherwise → **Stack** dropdown (shown when the challenge offers more than 1 stack, e.g., Java/Python/Node), **Start practice**, and **Start timed**.
- The **task ticket** rendered as formatted text (Markdown).
- **Your earlier sessions** (up to 5 completed sessions for this challenge, linking to their results).

---

### What actually happens behind the scenes (step by step)

#### 1. Three API calls fire to build the page
1. **`GET /api/v1/challenges/{slug}`** (`edge-gateway` → **`challenge-service :8081`** → PostgreSQL `challenge` DB)
   - Loads title, difficulty, `version`, `timeLimitMinutes`, `aiPolicy`, and supported `stacks` (`editable` and `deny` path patterns).
2. **`GET /api/v1/challenges/{slug}/versions/{version}/ticket`** (`edge-gateway` → **`challenge-service :8081`** → **RustFS / S3**)
   - Waits until call #1 returns `version` (`enabled: version !== undefined` in [ChallengePage.tsx](file:///home/ankit/code/DevAssess/frontend/src/catalog/ChallengePage.tsx#L30-L34)).
   - Reads the Markdown task text from S3 via [TicketStore.java](file:///home/ankit/code/DevAssess/services/challenge-service/src/main/java/dev/devassess/challenge/infra/storage/TicketStore.java#L27-L46), which limits ticket size to **256 KB** (`MAX_BYTES`) so a corrupted/giant object cannot eat service memory.
   - If the challenge is only an example seed row with no uploaded files yet, S3 returns missing → API returns `404` with code `TICKET_NOT_FOUND`, and the UI disables **Start** and says *"This example challenge has no files yet, so it cannot be started."*
3. **`GET /api/v1/me/sessions?limit=50`** (`edge-gateway` → **`assessment-service :8082`** → PostgreSQL `assessment` DB)
   - Checks if you already have an open session (`PROVISIONING`, `ACTIVE`, `SUBMITTING`, `EXPIRING`) for this challenge (`staleTime: 0` so it always checks fresh!).
   - Also pulls your last 5 `COMPLETED` sessions for the **Your earlier sessions** list.

#### 2. Why is the ticket stored in RustFS (S3) instead of PostgreSQL?
- DevAssess keeps **challenge files and content blobs** (starter repo archives, Markdown tickets, hidden test suites) in **object storage (RustFS, which speaks the AWS S3 API)** and keeps only **metadata + the S3 file key** in PostgreSQL.
- That keeps PostgreSQL small and fast, and switching from local RustFS to real Amazon S3 later is just a configuration change.

#### 3. Choosing Practice vs Timed (and Consent Before Recording)
- **Start practice:** Immediately starts a `PRACTICE` session (no deadline, **never recorded**).
- **Start timed:** Opens [RulesDialog.tsx](file:///home/ankit/code/DevAssess/frontend/src/components/RulesDialog.tsx#L12-L44) first!
  - Tells the candidate clearly:
    - Fixed time limit; clock starts when the workspace is ready and cannot be stopped.
    - You can submit once; time running out submits automatically.
    - **Recording notice:** Opened files, edits, pastes, tab focus leaves/returns, terminal commands, test runs, submissions, and AI tutor chats are recorded (deleted after 1 year for timed sessions, 180 days for contests).
  - Only when the user clicks **I agree, start now** does the frontend send `rulesAccepted: true` ([session/api.ts](file:///home/ankit/code/DevAssess/frontend/src/session/api.ts#L76-L87)). `assessment-service` refuses to start a timed or contest session if `rulesAccepted` is missing!

#### 4. Clicking Start (`POST /api/v1/sessions`) & `Idempotency-Key`
- [ChallengePage.tsx](file:///home/ankit/code/DevAssess/frontend/src/catalog/ChallengePage.tsx#L45-L55) generates a random UUID using `crypto.randomUUID()` and stores it in a React `useRef` map keyed by `mode + stack`.
- It sends **`POST /api/v1/sessions`** with:
  - Header **`X-XSRF-TOKEN`** (CSRF check by `edge-gateway`)
  - Header **`Idempotency-Key: <uuid>`**
  - JSON body: `{ challengeSlug, stackProfile, mode, rulesAccepted }`
- **Why `Idempotency-Key`?** Suppose you click **Start**, the server creates your session, and your Wi-Fi drops before the answer reaches your browser. When you click **Start** again, the browser sends the **exact same `Idempotency-Key`**. `assessment-service` recognizes that key in PostgreSQL and returns the **original session** instead of accidentally creating a second Docker sandbox!
- When the response comes back (`session.id`), React Router navigates immediately to **`/sessions/{session.id}`** (Step 4!).

---

### Only the New Tech / Concepts Added in Step 3
| Tool / Concept | What it did in Step 3 |
|---|---|
| **RustFS (S3-compatible object storage)** | Stores the Markdown task ticket (`devassess-dev-content` bucket); read by `TicketStore` (256 KB max) |
| **`assessment-service` (`:8082`)** | Owns sessions (practice, timed, contest), deadlines, and your session history |
| **TanStack Query `enabled` & `staleTime: 0`** | `enabled: version !== undefined` waits for the version before fetching the ticket; `staleTime: 0` always checks live open sessions |
| **TanStack Query `useMutation`** | Sends `POST /api/v1/sessions` (used for actions that *change* server data, unlike `useQuery` which reads) |
| **`Idempotency-Key` header** | Guarantees a retried or double-clicked `POST /api/v1/sessions` creates **only one** session |
| **HTML `<dialog>` (`RulesDialog`)** | Native modal asking for recording consent (`rulesAccepted: true`) before timed sessions |
| **`Markdown` component** | Safely renders the ticket text returned from S3 as formatted headings, lists, and code blocks |

---

### Security & Failure Checks for Step 3
- Example challenge with no S3 files → `404 TICKET_NOT_FOUND` → **Start** buttons disabled with a clear message.
- RustFS (S3) down → `503 STORAGE_UNAVAILABLE` → `ErrorBox` with **Try again**.
- Trying to start a `TIMED` session without `rulesAccepted: true` → refused by `assessment-service` (even if someone bypasses the browser dialog with `curl`!).
- Double-clicking **Start** or retrying after a lost network reply → same `Idempotency-Key` returns the same session ID, never creates two sessions.
