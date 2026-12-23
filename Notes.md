# DevAssess — Step-by-Step Learning Notes (From Zero)

> We learn DevAssess by **following one real user from the very first click to the end**.
> On each step, we only introduce the **exact screens, services, protocols, data stores, security checks, and tech stack** used in that step. No overwhelming dumps upfront, and every fact is verified against real code in this repository.

---

## Learning Roadmap (User Journey Order)

- [x] **Step 1 · Landing & Login Page** — Opening `http://localhost:5173`, clicking **Sign in with GitHub**, what happens behind the scenes (HTTP, OAuth2, BFF cookie, CSRF, Valkey, PostgreSQL), and how to find your `USER_ID` to become `ADMIN`
- [x] **Step 2 · Home Page (Challenge Catalog)** — What loads right after login, filters, cursor pagination ("Load more"), header menu, notification bell, and `challenge-service`
- [x] **Step 3 · Challenge Detail Page** — Opening a challenge, reading the ticket, choosing Practice vs Timed mode, and clicking **Start**
- [x] **Step 4 · Starting the Workspace (Creating the Docker Sandbox)** — How `assessment-service`, Outbox, Kafka, `workspace-service`, and `sandbox-node-agent` spin up a container
- [ ] **Step 5 · Coding Inside the Browser IDE** — File editor (Monaco + `ETag`), real terminal (`stream-gateway`, WebSocket, `tmux`, one-time ticket), visible tests, live preview (`preview-proxy` subdomain tunnel), autosave, suspend/resume, two-tab lock
- [ ] **Step 6 · Asking the AI Tutor** — `ai-assistant-service`, Spring AI, local Ollama (`qwen3:4b-instruct`), `Policy`, `CodeLimiter`, read-only `WorkspaceTools`
- [ ] **Step 7 · Clicking Submit & Seeing Your Score** — `submission-service` saga, S3 snapshot, Kafka share groups, `grader-worker`, clean-room anti-cheat grading, canaries, black-box HTTP tests, SSE live results
- [ ] **Step 8 · Contests, Leaderboard & Notifications** — Joining a contest, submitting, live rankings (Valkey sorted sets vs PostgreSQL truth), freeze, final standings, bell SSE + Mailpit email
- [ ] **Step 9 · Admin Pages** — Operations (`/admin`), creating a contest, session replay + signals + diffs + tutor transcript (`activity-service`, MongoDB buckets), re-grading with new grader revisions, append-only `audit_log`
- [ ] **Step 10 · Privacy (Export & Delete Account)** — Downloading your data and deleting an account across multiple services
- [ ] **Step 11 · Behind the Scenes & Interview Mastery** — Maven/BOM/`platform/` shared libraries, circuit breakers & rate limits, observability (Prometheus/SLO/Grafana/Loki/Tempo), security drills (`escape-suite.sh`, `backup-drill.sh`, `-Psbom`), "what broke and how we fixed it", and interview Q&A bank
- [ ] **Pre-Production Security Checklist (Phase 3 & Phase 6)** — Everything required before going live on the real internet (see bottom of this file)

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

### Deep Dive: Can an Attacker Steal Data During Login or From Frontend Headers?

Think like an attacker! Here is every realistic trick, **whether it works or fails**, and **exact reasons in plain English**.

#### 1. "We use HTTP and PKCE—can an attacker sniff my data on the network?"
- **On your laptop (`http://localhost`):** Safe, because traffic never leaves your own computer (`127.0.0.1`). Nobody on Wi-Fi can see it.
- **On the real internet (Wi-Fi / public network):** **Yes—plain HTTP would be completely readable by attackers** (called a *Man-in-the-Middle* or network-sniffing attack). PKCE alone does **not** encrypt network traffic!
- **How DevAssess protects against this in production:** Real deployments **must use HTTPS (TLS)**, which encrypts every URL, header, cookie, and JSON body in transit. Look at [edge-gateway application.yml](file:///home/ankit/code/DevAssess/services/edge-gateway/src/main/resources/application.yml#L264-L269) and [identity application.yml](file:///home/ankit/code/DevAssess/services/identity-service/src/main/resources/application.yml#L77-L81): **`RJSESSION`**, **`XSRF-TOKEN`**, and **`RJAUTH`** all already have **`secure: true`** set! That tells browsers: *"Never send this cookie over plain HTTP on a real domain"* (browsers only make an exception for `localhost`).

#### 2. "Can an attacker steal the 1-minute authorization code and log in as me?"
Even if an attacker somehow **does** steal that 1-minute code (from browser history, proxy logs, or a leaky link), **they still cannot exchange it for tokens** because of **4 separate locks**:
1. **Lock 1 — PKCE:** When `edge-gateway` starts login, it creates a random secret (`code_verifier`) kept only in server memory/session and sends only its one-way hash (`code_challenge`) to `identity-service`. To swap the stolen code for tokens, the attacker would need the *original secret*, which they never saw.
2. **Lock 2 — Client secret (`GATEWAY_CLIENT_SECRET`):** `identity-service` only accepts `/oauth2/token` requests from `edge-gateway` itself authenticated with `GATEWAY_CLIENT_SECRET`. The browser and attacker never have this secret.
3. **Lock 3 — Exact redirect URL match:** `identity-service` only sends codes to `${public-url}/login/oauth2/code/rj`. An attacker cannot change the redirect URL to `https://evil.com/steal`.
4. **Lock 4 — 1-minute lifetime + single-use:** The code expires after 60 seconds and stops working the moment `edge-gateway` exchanges it once.

#### 3. "Can an attacker steal tokens or cookies from frontend HTTP headers?"
Let's check every header and cookie one by one:
- **`Authorization: Bearer <jwt>` (your access token):** **Not even present in the browser!** The frontend never receives the JWT or refresh token—they live only inside **Valkey** on the backend. `edge-gateway` injects `Authorization: Bearer <jwt>` only *after* the request enters the server side (and strips any fake `Authorization` or `Cookie` header sent by a caller).
- **`RJSESSION` cookie (your session ID):** The browser sends it automatically on requests to DevAssess, **but**:
  - **`http-only: true`** → JavaScript (`document.cookie`) **cannot read it**. Even injected script code cannot copy it out!
  - **`secure: true`** → Sent **only** over HTTPS in production.
  - **`same-site: lax`** → Other websites cannot make your browser attach it to cross-site `POST`/`PUT`/`DELETE` requests.
- **`XSRF-TOKEN` cookie & `X-XSRF-TOKEN` header:**
  - *Can an evil website (`evil.com`) steal it?* **No.** The browser's **Same-Origin Policy** stops `evil.com` from reading cookies belonging to DevAssess. So `evil.com` can't copy the token into `X-XSRF-TOKEN`, and `edge-gateway` blocks the request with **`403 Forbidden`**.
  - *Can injected JavaScript running **inside** DevAssess (an XSS bug) read `XSRF-TOKEN`?* **Yes**—because our own JS needs to read it. If an attacker somehow runs malicious JS on our own domain, they could send requests *as you while your tab is open*. **However**, they still cannot steal your raw JWT, refresh token, or `RJSESSION` cookie to use later from their own computer!

#### 4. Other Login Tricks & How DevAssess Stops Them
- **Login CSRF (tricking you into logging into the attacker's account):** Blocked automatically by OAuth2's random **`state`** parameter (Spring Security verifies the returned `state` matches the one sent when login started).
- **Reusing an old logged-out session:** On login completion, `identity-service` destroys its temporary `RJAUTH` cookie. On sign-out (`POST /logout`), `edge-gateway` calls `/oauth2/revoke` and deletes the Valkey session—old cookies immediately return `401`.
- **Stolen/replayed refresh token (if leaked server-side):** `TheftDetectingAuthorizationService` stores SHA-256 hashes of every rotated refresh token. If an old one is ever replayed, it **revokes the entire login chain** and writes `REFRESH_TOKEN_REUSED` to `audit_log`.
- **Login brute-force / spam:** `edge-gateway` limits sign-in attempts per IP (`30/min`).
- **Impersonating someone by changing GitHub email:** `user_identities` links your account to GitHub's permanent numeric ID, never your email address.

#### 5. Honest Real-World Gaps (What Could Still Go Wrong Today)
No system is 100% invincible. Here are the honest limits right now:
- **XSS inside our own app:** Because we store no tokens in JS, XSS can't *steal* your tokens for later—but it could still perform actions *while you're logged in*. React escapes HTML by default, and in production we should also add a strict **Content-Security-Policy (CSP)** and `X-Frame-Options` headers on the gateway/CDN.
- **Compromised user device / malicious browser extension:** If malware or an evil Chrome extension is installed on your computer, it can read everything inside your browser directly—no website can completely prevent that.
- **Local laptop (`dev`) vs Production (AWS):** On your laptop, `http://localhost` and `AGENT_SECRET` over plain HTTP are safe only because everything stays on `127.0.0.1`. Going live on the internet requires **HTTPS (TLS)** everywhere, **mTLS** for `sandbox-node-agent`, **CSP/HSTS** security headers, and **signing-key rotation**.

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

---

## Pre-Production Security Checklist (Must Do Before Going Live — Phase 3 & Phase 6)

> Right now DevAssess already has strong **application-level** security (BFF `HttpOnly` cookies, CSRF, PKCE, refresh-token reuse detection, rate limits, circuit breakers, clean-room grading, `404` anti-enumeration, append-only `audit_log`).
> Localhost (`127.0.0.1`) is safe while testing alone because traffic never leaves your laptop. **Before opening DevAssess to real users on the internet**, these Phase 3 & Phase 6 items from [06_security.md](file:///home/ankit/code/DevAssess/docs/design/06_security.md#L177-L223) and [PROGRESS.md](file:///home/ankit/code/DevAssess/docs/PROGRESS.md#L350-L379) must be completed:

### 1. Transport & Browser Protection
- [ ] **HTTPS / TLS 1.2+ everywhere** (ALB / CloudFront certificates) — encrypts all traffic on the internet. Cookies (`RJSESSION`, `XSRF-TOKEN`, `RJAUTH`) already have `secure: true`, so browsers will enforce HTTPS automatically.
- [ ] **HSTS header** (`Strict-Transport-Security: max-age=31536000; includeSubDomains`) — forces browsers to never fall back to plain HTTP.
- [ ] **Content-Security-Policy (CSP)** — restricts which scripts/styles/frames/WebSockets the browser is allowed to load, cutting XSS risk sharply (test in report-only mode first because Monaco needs `blob:` workers and inline styles).
- [ ] **Clickjacking protection** (`frame-ancestors 'none'`) — stops other sites from embedding DevAssess in an invisible iframe.
- [ ] **WAF (Web Application Firewall)** in front of CloudFront/ALB to block common bot/attack traffic.

### 2. Service-to-Service & Sandbox Isolation
- [ ] **mTLS certificates** between `workspace-service` / `stream-gateway` / `preview-proxy` and `sandbox-node-agent` (replaces local shared `AGENT_SECRET` over plain HTTP, [ADR-025](file:///home/ankit/code/DevAssess/docs/design/10_decisions.md#L36)).
- [ ] **gVisor (`runsc`) runtime** for Docker sandboxes and graders — replaces local `runc` so a kernel bug cannot escape to the host ([ADR-006](file:///home/ankit/code/DevAssess/docs/design/10_decisions.md#L131-L147)).
- [ ] **Node agent hardening & disk quotas** (proper file ownership & XFS disk quotas, [ADR-024](file:///home/ankit/code/DevAssess/docs/design/10_decisions.md#L35)).
- [ ] **Kafka encryption & auth (`SASL_SSL` + SCRAM + ACLs)** instead of local `PLAINTEXT://localhost:9092`.
- [ ] **Private preview domain** (separate registrable domain like `*.preview.devassess-usercontent.example` over HTTPS, [ADR-019](file:///home/ankit/code/DevAssess/docs/design/10_decisions.md#L30)).

### 3. Secrets, Keys & Access Hardening
- [ ] **AWS Secrets Manager + IAM instance roles** — replaces local `dev/.env` and static credentials; rotate DB passwords, client secrets, and Kafka credentials quarterly.
- [ ] **JWT signing-key rotation** (rotate RSA keys every 90 days with a 1-day overlap so users aren't signed out during rotation).
- [ ] **AWS KMS encryption (`rj-hidden`)** — encrypt hidden tests so only grader/publisher roles can read them, and move **hidden tests to a private Git repository** ([ADR-027](file:///home/ankit/code/DevAssess/docs/design/10_decisions.md#L38)).
- [ ] **S3 Object Lock for audit logs** — stronger than a DB trigger alone because even a DB owner cannot delete locked S3 logs.
- [ ] **Switch off Swagger UI / springdoc** in production so attackers don't get a free interactive map of every API endpoint.
- [ ] **Recent sign-in check (`auth_time`) on admin actions** — force admins to re-authenticate before sensitive operations.
- [ ] **Multi-replica token renewal lock (`SharedTokenRenewal`)** + shared identity login session in Valkey before running multiple gateway/identity instances.
- [ ] **Penetration test & full load/chaos tests** (AWS FIS, Gatling, external security review) before public launch.
- [ ] **Set up AWS Budgets FIRST** before creating any cloud resource ([08 §9.1](file:///home/ankit/code/DevAssess/docs/design/08_operations.md)).

---

## Reference Deep Dive · TLS and mTLS, From the Ground Up

> Source: [The Cryptographic Handshake You Use Every Day](https://architmaheshwari.substack.com/p/the-cryptographic-handshake-you-use) by Archit (May 17, 2026)

### Where This Connects to DevAssess
- **One-way TLS (HTTPS):** In production (AWS CloudFront / ALB), every browser connecting to DevAssess verifies our publicly-trusted server certificate and encrypts all requests (`RJSESSION`, `XSRF-TOKEN`, JSON, SSE, WebSockets). Humans then authenticate inside the encrypted tunnel via GitHub OAuth2.
- **Mutual TLS (mTLS):** For internal machine-to-machine calls between `workspace-service` / `stream-gateway` / `preview-proxy` and `sandbox-node-agent` (port `8483` / `7070`), production replaces the local shared `AGENT_SECRET` ([ADR-025](file:///home/ankit/code/DevAssess/docs/design/10_decisions.md#L36)) with **mTLS** using an internal private CA—so both sides prove their identity cryptographically with zero passwords on the wire.

---

### 1. The Problem TLS Solves
Between your laptop and a server (`bank.com`) sit dozens of network hops (router, ISP, undersea cables, datacenter switches). Any hop could read, modify, or impersonate traffic. For a connection to be safe, **three guarantees** must hold:
1. **Confidentiality:** Nobody in the middle can read your messages.
2. **Authenticity:** You are really talking to `bank.com`, not an impostor.
3. **Integrity:** Nobody tampered with the messages along the way.

TLS achieves all three in one short handshake (~50 ms) before real application data flows.

---

### 2. Two Building Blocks
- **Symmetric encryption (e.g., AES):** Same secret key locks and unlocks. Extremely fast (gigabytes/sec). *Catch:* how do two strangers agree on a shared secret over a public network?
- **Public-key cryptography:** A mathematically linked pair:
  - **Private key** — kept secret forever.
  - **Public key** — shared openly with anyone.
  - You cannot work backwards from the public key to the private key. This enables:
    - **Signatures:** Private key signs data; anyone with the public key can verify who signed it and that it wasn't altered.
    - **Key agreement (Diffie-Hellman):** Derive a shared secret over a public channel without ever transmitting the secret itself.

*Public-key crypto is slow; symmetric crypto is fast.* So TLS uses public-key crypto **briefly at the start** to establish symmetric keys for everything that follows.

---

### 3. The TLS 1.3 Handshake (Step by Step)

```mermaid
sequenceDiagram
  participant C as "Client (your laptop)"
  participant S as "Server (bank.com)"

  Note over C,S: Phase 1 - Agree on a shared secret (unencrypted)
  C->>S: ClientHello: TLS version, ciphers, random, DH key share
  S->>C: ServerHello: chosen cipher, random, DH key share
  Note over C,S: Both sides derive the same shared secret.<br/>Every message from here on is encrypted.

  Note over C,S: Phase 2 - Server proves its identity (encrypted)
  S->>C: Certificate (signed by a trusted CA)
  S->>C: Signature over the handshake transcript
  S->>C: Finished (HMAC over the transcript)
  Note over C: Client verifies:<br/>1. CA's signature on the certificate<br/>2. Domain matches the site visited<br/>3. Server's signature against cert's public key<br/>4. Finished HMAC matches

  Note over C,S: Phase 3 - Client confirms, data flows
  C->>S: Finished (HMAC over the transcript)
  C->>S: GET /accounts (encrypted with shared key)
  S->>C: Response (encrypted with shared key)
```

#### Phase 1 · Agree on a Shared Secret (`ClientHello` & `ServerHello`)
- **Step 1 (`ClientHello`, unencrypted):** Client sends TLS version (1.3), supported encryption algorithms, a random number, and its **Diffie-Hellman (DH) public share**.
- **Step 2 (`ServerHello`, unencrypted):** Server replies with TLS 1.3, chosen algorithm, its random number, and its **DH public share**.
- Both sides combine their *own private number* with the *other side's public share* to compute the **exact same shared secret**. An eavesdropper saw both public shares fly past, but cannot derive the shared secret. From here on, **everything is encrypted** with symmetric keys!

#### How Diffie-Hellman Works (Toy Math Example)
Both sides publicly agree on base `g` and prime `p` (not secret):
- Let `g = 5`, `p = 23`.
- Client picks secret `a = 4` → sends `5^4 mod 23 = 625 mod 23 = 4`.
- Server picks secret `b = 3` → sends `5^3 mod 23 = 125 mod 23 = 10`.
- Client computes `10^4 mod 23 = 10000 mod 23 = 18`.
- Server computes `4^3 mod 23 = 64 mod 23 = 18`.
- Both arrive at **`18`** without ever sending `4` (`a`), `3` (`b`), or `18`! An attacker seeing only `4` and `10` cannot recover `a` or `b` (*discrete logarithm problem*). With real 2048-bit numbers or elliptic curves, reversing it is practically impossible.
- **HKDF (Key Derivation Function):** Real TLS doesn't use the raw shared secret directly. It feeds it + the random numbers from `ClientHello`/`ServerHello` through **HKDF** to produce separate keys (client→server encryption, server→client encryption, integrity checksums).

#### Phase 2 · Server Proves Its Identity (Encrypted)
A shared secret alone doesn't prove *who* is on the other end (an attacker could have run Diffie-Hellman pretending to be `bank.com`). So the server sends three encrypted messages:
1. **Certificate:** Contains the domain name (`bank.com`), the server's public key, and a signature from a **Certificate Authority (CA)** (e.g., Let's Encrypt, DigiCert), chained from leaf → intermediate CA → trusted root CA. Your OS/browser ships with ~150 trusted root CA public keys preinstalled.
2. **Signature over the handshake transcript:** Server hashes everything exchanged so far (`ClientHello`, `ServerHello`, certificate bytes) with **SHA-256** to get fingerprint `H`, signs it (`S = sign(H, private_key)`), and sends `S`.
   - Client hashes its own copy of the transcript → `H_client`, and checks `verify(S, H_client, public_key)`.
   - **If valid, one signature proves TWO things at once:**
     - *Identity:* Only the holder of the matching private key could create `S`.
     - *Integrity:* If even 1 byte of the handshake was altered in flight, `H_client` wouldn't match and verification fails.
   - **Important: Signing is NOT encryption.** Better mental model: `sign(data, private_key)` creates a verifiable token; `verify(token, data, public_key)` returns `true`/`false`. (Modern algorithms like ECDSA and Ed25519 don't "decrypt" at all.)
   - Stealing a copy of `bank.com`'s certificate does **not** help an attacker—it holds only the *public* key, not the private key.
3. **`Finished` (HMAC over the transcript):** Proves both sides derived the exact same session keys and saw the exact same negotiation.

#### Phase 3 · Client Confirms & Application Data Flows
Client sends its own `Finished` message, and then normal encrypted HTTPS requests flow (`GET /accounts`, cookies, JSON responses) using fast symmetric encryption for the rest of the connection.

#### Summary of What TLS Establishes
- Shared symmetric key (via **Diffie-Hellman + HKDF**)
- Verified server identity (via **CA-signed certificate + fresh signature**)
- Tamper detection over every negotiation byte (via **`Finished` HMAC**)

---

### 4. Mutual TLS (mTLS) — When Both Sides Prove Identity
Standard public-web TLS is **one-way TLS**: only the server shows a certificate; humans log in *afterwards* inside the encrypted tunnel (passwords, OAuth2, 2FA).

For **machine-to-machine** communication (like two internal microservices), there is no human typing a password. Storing passwords/tokens on disk risks leaks, accidental logging, and painful rotation. **mTLS** fixes this by having **both sides present certificates** during the handshake.

```mermaid
sequenceDiagram
  participant C as "Client (service A)"
  participant S as "Server (service B)"

  Note over C,S: Phase 1 - Same as standard TLS (unencrypted)
  C->>S: ClientHello: ciphers, random, DH key share
  S->>C: ServerHello: chosen cipher, random, DH key share
  Note over C,S: Shared secret derived. Encryption begins.

  Note over C,S: Phase 2 - Both sides prove identity (encrypted)
  S->>C: CertificateRequest (asks client for its certificate)
  S->>C: Certificate (signed by a CA the client trusts)
  S->>C: Signature over the transcript
  S->>C: Finished (HMAC over the transcript)
  Note over C: Client verifies server's certificate and signature

  C->>S: Certificate (signed by a CA the server trusts)
  C->>S: Signature over the transcript (using client's private key)
  C->>S: Finished
  Note over S: Server verifies client's certificate and signature.<br/>Reads client's identity from cert fields.

  Note over C,S: Phase 3 - Both identities proven, data flows
  C->>S: Application data (encrypted)
  S->>C: Application data (encrypted)
```

#### What Changes in mTLS?
Only **one extra step** in Phase 2: the server sends **`CertificateRequest`**. The client replies with:
1. Its own **certificate** (signed by a CA the server trusts — doesn't even have to be the same CA that signed the server's cert!).
2. A **signature over the handshake transcript** made with the client's private key.

The server verifies both and reads the client's identity (service name / username) straight from the certificate fields.

#### Why mTLS Is Great for Internal Systems
- **No passwords on the wire:** The private key never leaves the client's disk. Signatures cannot be replayed because every handshake uses fresh random numbers.
- **Authentication + encryption in one step:** By the time the connection opens, both sides already know exactly who they are talking to.
- **Centralized control:** Run your own internal CA; revoke a service by revoking its cert; rotate by issuing a new cert before expiry.

#### Trade-offs of mTLS
- **Certificate management is real work:** Every service needs a cert that expires and must be renewed before it breaks (tools like `cert-manager`, HashiCorp Vault, Istio, or Linkerd automate this).
- **Trust distribution:** Every service must carry the right CA root certificate(s) in its trust store.

#### Quick Tour: mTLS in Kubernetes
Almost every internal connection in Kubernetes uses mTLS anchored by a **cluster CA** (plus often a separate **etcd CA**, and a **public CA** like Let's Encrypt at the external Ingress edge):
- **API server:** Front door; holds separate certs for serving clients, calling etcd, and calling kubelets.
- **etcd:** Cluster DB; mTLS between etcd nodes and with the API server.
- **kubelet:** Worker node agent; holds a serving cert (for `kubectl exec`/logs) and a client cert (for fetching pod specs).
- **Controllers & scheduler:** Client certs identifying each component.
- **`kubectl` (human admin):** Your `kubeconfig` holds a client cert.
- **Pods:** Slight exception—typically authenticate with signed JWT service account tokens, while verifying the API server's TLS cert via the mounted cluster CA cert.
- **Service meshes (Istio / Linkerd):** Often add a third CA for pod-to-pod mTLS.

---

### 5. One-Sentence Mental Model
- **TLS:** Encrypts the channel and proves the **server's** identity—ideal for the public web where humans authenticate separately inside the tunnel.
- **mTLS:** Encrypts the channel and proves **both** identities during the handshake—ideal for machine-to-machine traffic with no human in the loop.

---

## Step 4 · Starting the Workspace (Creating the Docker Sandbox)

### What you see as a user
Right after you click **Start practice** (or **I agree, start now** for timed mode), the browser jumps to **`/sessions/{sessionId}`**.
For a few seconds (or ~1.9 s if a warm sandbox is waiting!), you see a loading/starting status while your workspace is being prepared. Then the browser IDE opens!

*Why doesn't `POST /api/v1/sessions` wait until the Docker container finishes starting?*
Creating a Docker container and copying starter files can take several seconds. Holding the HTTP request open that long risks timeouts and drops connections. Instead, DevAssess **returns immediately** with status `PROVISIONING` and builds the container reliably in the background—then the session flips to **`ACTIVE`**.

---

### What actually happens behind the scenes (step by step)

```mermaid
sequenceDiagram
  participant B as Browser
  participant AS as assessment-service (:8082)
  participant OB as outbox table + OutboxRelay
  participant K as Kafka
  participant WS as workspace-service (:8083)
  participant NA as sandbox-node-agent (:7070)
  participant D as Docker Engine

  B->>AS: POST /api/v1/sessions (Idempotency-Key)
  AS->>AS: 1. Call challenge-service for LaunchSpec (outside DB TX!)
  AS->>AS: 2. One DB TX: INSERT session (PROVISIONING) + INSERT outbox (SessionCreatedV1)
  AS-->>B: 201 Created (PROVISIONING) — UI moves to /sessions/:id
  OB->>K: 3. OutboxRelay polls every 200 ms -> publishes to assessment.session-events.v1
  K->>WS: 4. SessionEventsListener checks processed_events & writes sandbox row (CREATING)
  WS->>WS: 5. Provisioner background thread claims work (150 s lease) & reserves node RAM
  WS->>NA: 6. HTTP create + hydrate (AGENT_SECRET)
  NA->>D: 7. Create container (network: none) + unpack starter files from S3
  WS->>K: 8. Outbox emits SandboxReadyV1 -> workspace.sandbox-events.v1
  K->>AS: 9. Guarded UPDATE: PROVISIONING -> ACTIVE (starts timer if timed!)
  B->>WS: 10. UI polls GET /workspace & /sessions/:id -> opens IDE!
```

#### Stage 1 · `assessment-service` checks rules & saves session + event TOGETHER
Inside [SessionService.java](file:///home/ankit/code/DevAssess/services/assessment-service/src/main/java/dev/devassess/assessment/app/SessionService.java#L65-L108):
1. **Idempotency check:** Looks up `(userId, idempotencyKey)` in PostgreSQL. If the same click was already saved, returns that original session immediately (if the key was reused with a *different* challenge/mode, throws `422 IDEMPOTENCY_KEY_REUSED`).
2. **Mode & consent check:** Rejects `TIMED`/`CONTEST` if `rulesAccepted` is `false`.
3. **Gets `LaunchSpec` from `challenge-service`:** Calls `/internal/v1/challenges/...` using its own service token (scope `challenge.read`). Notice line 80 explicitly runs this **outside** the database transaction (`// not in the transaction: slow`) so a slow HTTP call never locks up a PostgreSQL connection!
4. **One atomic database transaction (Transactional Outbox pattern):**
   - Inserts the new `sessions` row with status **`PROVISIONING`**.
   - Inserts a **`SessionCreatedV1`** row into the **`outbox`** table in the **exact same database transaction**.
   - **Why NOT call Kafka directly?** If you updated PostgreSQL *then* sent to Kafka and Kafka was down (or the app crashed in between), the session would be stuck in `PROVISIONING` forever with no event! Writing to `outbox` inside the same transaction guarantees: **either both commit together, or neither does.**
5. Returns immediately to the browser so the page opens `/sessions/{id}`.

#### Stage 2 · `OutboxRelay` sends the event to Kafka safely
Inside [OutboxRelay.java](file:///home/ankit/code/DevAssess/platform/outbox-starter/src/main/java/dev/devassess/platform/outbox/OutboxRelay.java#L31-L99):
- Runs on its own **virtual thread**, waking up every **200 ms** (`PAUSE = 200ms`).
- Uses **ShedLock** (a lock row in the PostgreSQL `shedlock` table) so even if 3 copies of `assessment-service` are running, **only one** relay publishes events at a time.
- Publishes `SessionCreatedV1` to Kafka topic **`assessment.session-events.v1`** (keyed by `sessionId` so events for one session stay in order), then marks the row as published.
- If Kafka is stopped, the event simply waits safely in `outbox` and retries every 2 seconds until Kafka comes back—**nothing is lost!**
- *Trade-off:* If the relay crashes *after* Kafka received the message but *before* marking the row published, it will send the event again on restart (**at-least-once delivery**). That is why every consumer must tolerate duplicates!

#### Stage 3 · `workspace-service` receives the event (without doing slow work inside Kafka!)
Inside [SessionEventsListener.java](file:///home/ankit/code/DevAssess/services/workspace-service/src/main/java/dev/devassess/workspace/infra/messaging/SessionEventsListener.java#L30-L51):
- **Duplicate protection (`ProcessedEvents`):** First checks `processed.firstTime(event.eventId())` (table `processed_events`) inside the same transaction. If this event ID was already handled, it returns immediately!
- **Does NOT start Docker right here:** It simply saves a row in `sandboxes` with state **`CREATING`** and commits quickly.
  - **Why?** Starting Docker takes seconds. Doing slow work inside a Kafka listener blocks the partition and breaks badly if the service crashes halfway through.

#### Stage 4 · `Provisioner` picks up work & reserves a host node
Inside [Provisioner.java](file:///home/ankit/code/DevAssess/services/workspace-service/src/main/java/dev/devassess/workspace/app/Provisioner.java#L34-L189):
- Background virtual threads (up to `PARALLEL = 8`) poll PostgreSQL for sandbox rows needing work, claiming each with a **150-second lease**. If a process crashes mid-step, another attempt resumes automatically once the lease expires.
- **Finding a host (`place()`):** Looks for a healthy node in the `nodes` table with enough free RAM and atomically reserves memory (`nodes.reserve(...)` + `sandboxes.setNode(...)` in one transaction). If no node has free RAM, it can even sacrifice an unused warm sandbox (`sandboxes.sacrificeWarm()`) to make room!
- *(If a **warm sandbox** already exists for this stack, `workspace-service` claims it with `FOR UPDATE SKIP LOCKED` instead of building a fresh container!)*

#### Stage 5 · `sandbox-node-agent` creates the Docker container
- `workspace-service` calls **`sandbox-node-agent` (`:7070`)** over HTTP using the shared secret **`AGENT_SECRET`** (in production, replaced by **mTLS**!).
- **Two idempotent calls** (safe to retry if a network glitch happens):
  1. **`agent.create(...)`** → tells Docker Engine to start the stack image (Java/Python/Node) with strict RAM limit and **`network: none`** (no internet, no access to DBs).
  2. **`agent.hydrate(...)`** → downloads the starter repository archive from **RustFS (S3)**, verifies its **SHA-256 checksum**, and unpacks it into the container's workspace folder.
- *Why does `sandbox-node-agent` run on the host outside Docker?* Because the candidate gets a shell inside the container—putting the agent outside ensures they can never kill or tamper with it or steal `AGENT_SECRET`.

#### Stage 6 · Flipping from `PROVISIONING` → `ACTIVE`
- Once `hydrate` finishes, `Provisioner` marks the sandbox `READY` and writes **`SandboxReadyV1`** into `workspace-service`'s **`outbox`** → Kafka topic **`workspace.sandbox-events.v1`**.
- `assessment-service` receives `SandboxReadyV1` and runs [SessionService.sandboxReady()](file:///home/ankit/code/DevAssess/services/assessment-service/src/main/java/dev/devassess/assessment/app/SessionService.java#L214-L219):
  - **Guarded SQL update:** `UPDATE sessions SET status = 'ACTIVE', ... WHERE id = :id AND status = 'PROVISIONING'` (only changes if it's still `PROVISIONING`, never overwrites a cancelled/failed session!).
  - If the session is **`TIMED`** or **`CONTEST`**, **now** the countdown clock officially starts (`deadlineAt` is calculated on the server—never trusted from the browser clock!).
  - Emits **`SessionActivatedV1`**.
- Meanwhile, the browser polls `/api/v1/sessions/{id}` and `/workspace`, sees `ACTIVE` + `READY`, and opens the Browser IDE (Step 5!).

---

### Only the New Tech / Concepts Added in Step 4
| Tool / Concept | What it did in Step 4 |
|---|---|
| **Transactional Outbox (`outbox` + `OutboxRelay`)** | Saves data + event in **one DB transaction**, then polls every 200 ms to publish to Kafka—zero lost events if Kafka goes down |
| **ShedLock (`shedlock` table)** | DB-backed lock ensuring only **one** copy of `OutboxRelay` runs even if multiple replicas of a service exist |
| **Apache Kafka (`assessment.session-events.v1`, `workspace.sandbox-events.v1`)** | Durable async message bus connecting `assessment-service` ↔ `workspace-service` without tight coupling |
| **Idempotent consumers (`processed_events`)** | Records every handled `eventId` in the same DB transaction so duplicate Kafka deliveries are safely ignored |
| **Guarded SQL updates** | `UPDATE ... WHERE status = 'PROVISIONING'` prevents race conditions and invalid state jumps |
| **`workspace-service` (`:8083`) & `Provisioner`** | Orchestrates sandboxes, tracks host node RAM, claims warm sandboxes, and runs slow Docker work on background virtual threads with a 150 s lease |
| **`sandbox-node-agent` (`:7070`)** | Trusted host daemon (outside Docker) authenticated via `AGENT_SECRET` (mTLS in prod) that creates containers and unpacks starter files |
| **Docker (`network: none`)** | Runs the candidate's isolated container with pinned stack image, RAM cap, and zero network access |
| **SHA-256 verification** | `starterSha256` confirms the starter files downloaded from S3 were not corrupted or tampered with |

---

### Security & Failure Checks for Step 4
- **Kafka is stopped when you click Start:** Session is saved safely as `PROVISIONING`, event waits in `outbox`. The moment Kafka restarts, `OutboxRelay` sends it and the session becomes `ACTIVE` automatically!
- **`workspace-service` crashes mid-provisioning:** On restart, `Provisioner` re-claims the row after its 150 s lease and finishes `create`/`hydrate` cleanly (both agent calls accept retries safely).
- **No free RAM on any host node:** `Provisioner` sacrifices an unused warm sandbox if available; if still no room after 2 minutes (`GIVE_UP`), fails the session cleanly with `NO_CAPACITY` (never leaves the user spinning forever).
- **User already has an open session for the same challenge:** PostgreSQL unique index triggers `DuplicateKeyException` → returns **`409 SESSION_ALREADY_OPEN`**.
- **Timed clock fairness:** The timer does **not** start while the container is booting—it starts only when `SandboxReadyV1` arrives and `status` becomes `ACTIVE`!
