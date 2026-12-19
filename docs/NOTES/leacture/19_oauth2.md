# OAuth2 (Login with Google and GitHub)

- **Video:** [starts at 44:40:32](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=160832s)
- **Lecturer's code:** [spring6yt](https://github.com/navinreddy20/spring6yt) → `Part39- Spring Security 6 Google and Github Login using OAuth2` (Spring Boot 3.3.2, Spring Security 6.3). Same idea in [spring6-course](https://github.com/navinreddy20/spring6-course) → `14.2 OAuth2`.
- **Tested here with:** JDK 25. Real Google/GitHub logins need your own registered apps, so:
  1. Part39 was run with **dummy** client ids to check the login page and the exact redirects it builds for Google and GitHub.
  2. A **complete** OAuth2 / OpenID Connect login was run against a local authorization server (**Spring Authorization Server**, section 10), with Part39 as the client, driven step by step with curl.

  All outputs are real.

---

## 1. The problem OAuth2 solves

Before OAuth: an app that wanted your Gmail contacts asked for your **Google password**. Then it could do anything with your account, forever, and you couldn't take back access without changing the password.

**OAuth 2.0** ([RFC 6749](https://www.rfc-editor.org/rfc/rfc6749), 2012) is a standard for **delegated authorization**: you let an app access *some* of your data at another service, **without giving it your password**. The app gets a limited, expiring **access token** instead.

**OpenID Connect (OIDC)** (2014) is a thin layer on top of OAuth2 for **authentication**: "who is this user?". It adds an **ID token** (a JWT about the user) and a `userinfo` endpoint. "Login with Google" is OIDC.

| | OAuth2 | OpenID Connect |
|---|---|---|
| Answers | What may this app access? | Who is the user? |
| Main token | Access token (for APIs) | **ID token** (JWT about the user) + access token |
| Trigger | scopes like `read`, `repo`, `email` | scope **`openid`** |
| Example | App reads your GitHub repos | "Sign in with Google" |

Benefits of "Login with Google/GitHub" for your app: no passwords to store or hash, no sign-up form, the provider handles 2FA and account recovery.

---

## 2. The four roles

| Role | Who | In this project |
|---|---|---|
| **Resource owner** | The user | You |
| **Client** | The app wanting access | The Spring Boot app on `localhost:8080` |
| **Authorization server** | Authenticates the user, issues tokens | Google / GitHub (`accounts.google.com`, `github.com`) or the local Spring Authorization Server |
| **Resource server** | API holding the user's data, accepts access tokens | Google/GitHub APIs (`userinfo`, `api.github.com/user`) |

The client must be **registered** with the authorization server first: it gets a **client id** (public) and **client secret** (private), and declares its **redirect URI**.

---

## 3. Authorization Code flow (what "Login with Google" does)

```
 Browser            Client app (:8080)                    Authorization server (Google)
    │ GET /                │                                           │
    │─────────────────────►│ not logged in                             │
    │◄─ 302 /login ────────│                                           │
    │ click "Google" → GET /oauth2/authorization/google                │
    │─────────────────────►│ make random state (+ nonce)               │
    │◄─ 302 https://accounts.google.com/o/oauth2/v2/auth?              │
    │       response_type=code&client_id=…&scope=openid profile email  │
    │       &state=…&redirect_uri=http://localhost:8080/login/oauth2/code/google&nonce=…
    │─────────────────────────────────────────────────────────────────►│ (1) user logs in AT GOOGLE
    │                                                                  │ (2) consent: "app wants your profile, email"
    │◄─ 302 http://localhost:8080/login/oauth2/code/google?code=XYZ&state=… ─│
    │─────────────────────►│ check state                               │
    │                      │ POST /token  code=XYZ + client_id + client_secret   (server-to-server,
    │                      │──────────────────────────────────────────►│  browser never sees it)
    │                      │◄──── access_token, id_token, (refresh_token) ─│
    │                      │ verify id_token, load user info            │
    │◄─ 302 / (logged in, JSESSIONID) ─│                                │
```

Key points:

- The user types the password **only at Google**. The client never sees it.
- The browser only carries a short-lived, one-time **code**. Tokens are fetched by the client **server-to-server**, authenticated with the client secret.
- **`state`**: random value the client checks on return, which stops forged callbacks (CSRF on the login).
- **`nonce`** (OIDC): put into the ID token, which stops replay of an old ID token.
- **`redirect_uri`** must exactly match what was registered, so codes can't be sent to an attacker's site.

Other grant types:

| Grant | Use |
|---|---|
| **Authorization Code** (+ PKCE) | Web apps, mobile, SPAs: the standard |
| **Client Credentials** | Machine-to-machine, no user (section 10) |
| **Refresh Token** | Get a new access token without asking the user again |
| Device Code | TVs, CLIs |
| ~~Implicit~~, ~~Password~~ | Deprecated (OAuth 2.1): tokens in URLs / app collects the password |

**PKCE** ("pixie", RFC 7636): the client sends a hash of a random secret with the authorize request and the secret itself with the token request, so a stolen code is useless. Required for apps that can't keep a secret (mobile, SPA); Spring uses it for public clients.

---

## 4. The lecturer's project (Part39)

**Dependencies** (Spring Initializr: *OAuth2 Client*, *Spring Web*):

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-oauth2-client</artifactId>   <!-- includes spring-boot-starter-security -->
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
</dependency>
```

**Controller:**

```java
@RestController
public class HelloController {

    @GetMapping("/")
    public String greet() {
        return "Welcome to Telusko, telusko.com";
    }
}
```

**Security config:**

```java
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .oauth2Login(Customizer.withDefaults());
        return http.build();
    }
}
```

`oauth2Login(...)` replaces form login: the login page shows a link per provider, and Spring handles the whole Authorization Code flow.

**`application.properties`** (the lecturer's file has real ids and secrets committed; shown here with placeholders):

```properties
spring.application.name=SpringOauth2Demo

#for Google
spring.security.oauth2.client.registration.google.client-id=<your-google-client-id>.apps.googleusercontent.com
spring.security.oauth2.client.registration.google.client-secret=<your-google-client-secret>

#for Github
spring.security.oauth2.client.registration.github.client-id=<your-github-client-id>
spring.security.oauth2.client.registration.github.client-secret=<your-github-client-secret>
```

Only id and secret are needed because Spring knows **Google, GitHub, Facebook and Okta** already (`CommonOAuth2Provider`): authorization URL, token URL, user-info URL, default scopes.

> **Never commit client secrets.** The repo has them in plain text; anyone could impersonate that app with them (until they're revoked). Use environment variables:
> ```properties
> spring.security.oauth2.client.registration.google.client-secret=${GOOGLE_CLIENT_SECRET}
> ```
> ```bash
> export GOOGLE_CLIENT_SECRET=...            # Linux / macOS
> ```
> ```bat
> set GOOGLE_CLIENT_SECRET=...               :: Command Prompt
> ```
> ```powershell
> $env:GOOGLE_CLIENT_SECRET = "..."          # PowerShell
> ```
> The tested copy used `${GOOGLE_CLIENT_ID:dummy-google-id}` style placeholders (`:` gives a default).

---

## 5. What Part39 does (real run, dummy ids)

Filters in the chain (compare with form login in [17_spring_security.md](17_spring_security.md), section 2):

```
DisableEncodeUrlFilter, WebAsyncManagerIntegrationFilter, SecurityContextHolderFilter, HeaderWriterFilter, CorsFilter,
CsrfFilter, LogoutFilter,
OAuth2AuthorizationRequestRedirectFilter,     ← handles /oauth2/authorization/{registrationId}: redirects to the provider
OAuth2LoginAuthenticationFilter,              ← handles /login/oauth2/code/{registrationId}: exchanges the code, logs in
DefaultLoginPageGeneratingFilter, DefaultLogoutPageGeneratingFilter, RequestCacheAwareFilter,
SecurityContextHolderAwareRequestFilter, AnonymousAuthenticationFilter, ExceptionTranslationFilter, AuthorizationFilter
```

No `UsernamePasswordAuthenticationFilter`, no `BasicAuthenticationFilter`, and **no generated password** in the log.

| Request | Result |
|---|---|
| `GET /` | `302` → `http://localhost:8080/login` (also for API clients: there's no 401 entry point here) |
| `GET /login` | Page with links `GitHub` → `/oauth2/authorization/github`, `Google` → `/oauth2/authorization/google` |
| `GET /oauth2/authorization/google` | `302` to Google (below) |
| `GET /oauth2/authorization/github` | `302` to GitHub (below) |
| `GET /login/oauth2/code/google?code=abc&state=forged` | `302` → `/login?error` (unknown state rejected) |

Redirect to Google:

```
https://accounts.google.com/o/oauth2/v2/auth?response_type=code
     &client_id=dummy-google-id
     &scope=openid%20profile%20email
     &state=M8ICyPtUmN2IQcdCFTDaPppz6IlEgHW7YrtqAUMahvw%3D
     &redirect_uri=http://localhost:8080/login/oauth2/code/google
     &nonce=3kc4rV8Z-0eEqcSavqNQtRTskX_BTmYq1Q6CmZ2qMh8
```

Redirect to GitHub:

```
https://github.com/login/oauth/authorize?response_type=code
     &client_id=dummy-github-id
     &scope=read:user
     &state=8hkSllAXENvPdokpYelox6m4bZgKWbBa1wrl4LWwDi4%3D
     &redirect_uri=http://localhost:8080/login/oauth2/code/github
```

The difference: Google asks for `openid` (it's **OpenID Connect**, so you get an ID token and a `nonce` is sent); GitHub is **plain OAuth2** (scope `read:user`, no ID token; Spring calls GitHub's user API instead).

The default **redirect URI** is `{baseUrl}/login/oauth2/code/{registrationId}`. That's the exact URL to register with each provider.

---

## 6. Registering your app with Google and GitHub

**Google** ([console.cloud.google.com](https://console.cloud.google.com)):

1. Create/select a project.
2. *APIs & Services* → *OAuth consent screen*: app name, support email; *External*; add yourself as a test user.
3. *Credentials* → *Create credentials* → *OAuth client ID* → type **Web application**.
4. *Authorized redirect URIs*: `http://localhost:8080/login/oauth2/code/google`
5. Copy the **Client ID** and **Client secret** into the properties (or env vars).

**GitHub** ([github.com/settings/developers](https://github.com/settings/developers)):

1. *OAuth Apps* → *New OAuth App*.
2. Homepage URL `http://localhost:8080`, **Authorization callback URL** `http://localhost:8080/login/oauth2/code/github`.
3. *Register* → copy the Client ID → *Generate a new client secret* → copy it (shown once).

Then run the app, open `http://localhost:8080`, pick a provider, log in there, approve, and you land on "Welcome to Telusko". Use a private window (or log out) to test again.

A wrong redirect URI gives an error page **at the provider** (Google: `Error 400: redirect_uri_mismatch`), since the URI must match exactly (port and path included).

---

## 7. Who logged in? `OAuth2User` / `OidcUser`

After login the `Authentication` is an `OAuth2AuthenticationToken`. The principal depends on the provider:

| Provider | Principal type | Name attribute (`auth.getName()`) |
|---|---|---|
| Google (OIDC, scope `openid`) | `OidcUser` (`DefaultOidcUser`) | `sub` (a numeric Google id) |
| GitHub (OAuth2 only) | `OAuth2User` (`DefaultOAuth2User`) | `id` |

```java
@GetMapping("/user")
public Map<String, Object> user(@AuthenticationPrincipal OAuth2User user) {
    return user.getAttributes();                // Google: sub, name, email, picture… | GitHub: login, id, avatar_url, name…
}
```

To get the tokens themselves:

```java
@GetMapping("/token")
public String token(@RegisteredOAuth2AuthorizedClient OAuth2AuthorizedClient client) {
    return client.getAccessToken().getTokenValue();   // use it to call the provider's API on the user's behalf
}
```

Section 10 shows real output of both.

---

## 8. Customizing (common needs)

```java
http.authorizeHttpRequests(auth -> auth
        .requestMatchers("/", "/public/**").permitAll()
        .anyRequest().authenticated())
    .oauth2Login(o -> o
        .loginPage("/login")                       // your own page with "Sign in with Google" buttons
        .defaultSuccessUrl("/dashboard", true))     // where to go after login
    .logout(l -> l.logoutSuccessUrl("/"));
```

```properties
# fewer/more permissions
spring.security.oauth2.client.registration.google.scope=openid,email
# any other provider (not built in): give the endpoints, or just the issuer for OIDC providers
spring.security.oauth2.client.provider.keycloak.issuer-uri=http://localhost:8180/realms/demo
```

Combining with your own users: `formLogin(...)` and `oauth2Login(...)` can both be enabled; save new OAuth users to your DB with a custom `OAuth2UserService` / `OidcUserService`.

Logging out of your app does **not** log the user out of Google/GitHub.

---

## 9. OAuth2 vs JWT vs sessions

| | Session login (Security part) | JWT (previous part) | OAuth2 / OIDC login |
|---|---|---|---|
| Who checks the password | Your app | Your app (`/login`) | **The provider** (Google, GitHub, Keycloak) |
| Your app stores passwords | yes (BCrypt) | yes | **no** |
| Token format | `JSESSIONID` cookie | JWT you sign (HS256) | Provider's tokens (Google ID token = JWT signed with RS256) |
| After login (Part39) | session | stateless token | **session** (Spring keeps the login in `JSESSIONID`) |

OAuth2 is a **protocol** (who issues tokens, how). JWT is a **token format** often used inside it. They complement each other: an OAuth2 authorization server usually issues JWTs.

---

## 10. A complete flow with a local authorization server

To see every step without Google, a local **Spring Authorization Server** (the Spring team's OAuth2/OIDC server) was set up, and Part39 (with one extra provider) acted as the client.

### The authorization server (port 9000)

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-oauth2-authorization-server</artifactId>
</dependency>
```

```properties
server.port=9000
spring.security.user.name=navin
spring.security.user.password=n@123
spring.security.oauth2.authorizationserver.client.demo.registration.client-id=demo-client
spring.security.oauth2.authorizationserver.client.demo.registration.client-secret={noop}demo-secret
spring.security.oauth2.authorizationserver.client.demo.registration.client-authentication-methods=client_secret_basic
spring.security.oauth2.authorizationserver.client.demo.registration.authorization-grant-types=authorization_code,refresh_token,client_credentials
spring.security.oauth2.authorizationserver.client.demo.registration.redirect-uris=http://localhost:8080/login/oauth2/code/local
spring.security.oauth2.authorizationserver.client.demo.registration.scopes=openid,profile,read
spring.security.oauth2.authorizationserver.client.demo.require-authorization-consent=true
```

Plus an empty `@SpringBootApplication` class. That's a working OIDC provider.

### The client: Part39 plus one provider

```properties
spring.security.oauth2.client.registration.local.client-id=demo-client
spring.security.oauth2.client.registration.local.client-secret=demo-secret
spring.security.oauth2.client.registration.local.scope=openid,profile,read
spring.security.oauth2.client.registration.local.authorization-grant-type=authorization_code
spring.security.oauth2.client.registration.local.client-name=Local Auth Server
spring.security.oauth2.client.provider.local.issuer-uri=http://127.0.0.1:9000
```

`issuer-uri` is enough: at startup the client reads `http://127.0.0.1:9000/.well-known/openid-configuration` and learns all endpoints. (The auth server uses `127.0.0.1` and the client `localhost`, so their `JSESSIONID` cookies don't overwrite each other in a browser: cookies are shared across ports of the same host name.)

Consequence (tested): if the auth server isn't running when the client starts, the **client fails to start**:

```
Caused by: org.springframework.web.client.ResourceAccessException: I/O error on GET request for "http://127.0.0.1:9000/.well-known/openid-configuration": Connection refused: getsockopt
```

### Discovery and keys

```
"issuer":"http://127.0.0.1:9000"
"authorization_endpoint":"http://127.0.0.1:9000/oauth2/authorize"
"token_endpoint":"http://127.0.0.1:9000/oauth2/token"
"jwks_uri":"http://127.0.0.1:9000/oauth2/jwks"
"userinfo_endpoint":"http://127.0.0.1:9000/userinfo"
"revocation_endpoint":"http://127.0.0.1:9000/oauth2/revoke"
"introspection_endpoint":"http://127.0.0.1:9000/oauth2/introspect"
```

`/oauth2/jwks` publishes the **public** key: `{"keys":[{"kty":"RSA","e":"AQAB","kid":"80ab3e85-…","n":"jqNM…`. Tokens are signed with **RS256** (private key); anyone can verify them with this public key (compare HS256 in [18_jwt.md](18_jwt.md)).

### The login, step by step (real)

```
1  client  GET /                                   → 302 /login
   login page links: GitHub, Local Auth Server, Google
2  client  GET /oauth2/authorization/local          → 302 http://127.0.0.1:9000/oauth2/authorize?response_type=code
                                                        &client_id=demo-client&scope=openid%20profile%20read
                                                        &state=VQWcvRk-…&redirect_uri=http://localhost:8080/login/oauth2/code/local&nonce=iwh6_…
3  auth    GET /oauth2/authorize (not logged in)    → 302 http://127.0.0.1:9000/login
4  auth    POST /login navin / n@123               → 302 back to /oauth2/authorize?...
5  auth    consent page: "Consent required — demo-client wants to access your account navin" (checkboxes: read, profile)
6  auth    POST consent (approve)                   → 302 http://localhost:8080/login/oauth2/code/local?code=pnLNpayKgQ…&state=np25Yk2_…
7  client  GET callback  (client swaps code for tokens, server-to-server) → 302 http://localhost:8080/?continue
8  client  GET /                                   → Welcome to Telusko, telusko.com
```

Note step 3: the auth server only redirects to its login page for browser requests (`Accept: text/html`). The same request without it got `401`.

`GET /user` on the client (the endpoint from section 7, extended):

```
"name":"navin"
"authClass":"OAuth2AuthenticationToken"
"principalClass":"DefaultOidcUser"
"authorities":"[OIDC_USER, SCOPE_openid, SCOPE_profile, SCOPE_read]"
"claims":"[sub, aud, azp, auth_time, iss, exp, iat, nonce, jti, sid]"
"accessTokenScopes":"[read, openid, profile]"
"accessTokenExpiresAt":"2026-12-18T14:31:05.804684200Z"
"refreshToken":"present"
```

Decoded tokens:

```
ID token     : {"sub":"navin","aud":"demo-client","azp":"demo-client","auth_time":1797603965,"iss":"http://127.0.0.1:9000",
                "exp":1797605765,"iat":1797603965,"nonce":"05Bj6LjN…","jti":"d6476766-…","sid":"V2tmA1XO…"}     ← 30 min
access token : {"sub":"navin","aud":"demo-client","nbf":1797603965,"scope":["read","openid","profile"],
                "iss":"http://127.0.0.1:9000","exp":1797604265,"iat":1797603965,"jti":"4e3baf20-…"}             ← 5 min
```

- **ID token** = for the *client*: who logged in (`sub`), for which app (`aud`), the `nonce` it sent.
- **Access token** = for *APIs*: what it may do (`scope`). `userinfo` with it → `{"sub":"navin"}`.
- Authorities: `SCOPE_xxx` per granted scope and `OIDC_USER`, so rules can use `hasAuthority("SCOPE_read")`.

Security checks (real):

| Attempt | Result |
|---|---|
| Use the same `code` again at `/oauth2/token` | `{"error":"invalid_grant"}`: codes are **one-time** |
| Replay the callback URL in another client session | `302 /login?error` (no matching saved `state`) |
| Wrong password at the auth server | `302 /login?error` there; the client never learns the password |
| User clicks **Cancel** on consent | auth server → `…/login/oauth2/code/local?error=access_denied&…`, client → `/login?error` |
| Second login, new sessions | Login form again, but **no consent page**: consent is remembered |
| New client session, same auth-server session | No login form and no consent, straight back with a code: **single sign-on** |

### Client Credentials (machine-to-machine)

No user involved: a backend service authenticates as itself.

```bash
curl -u demo-client:demo-secret -d "grant_type=client_credentials&scope=read" http://127.0.0.1:9000/oauth2/token
```

```
{"access_token":"eyJraWQiOiI4MGFi…","scope":"read","token_type":"Bearer","expires_in":299}
header : {"kid":"80ab3e85-810b-409d-804a-a5168f0ddbaa","alg":"RS256"}       ← kid matches the JWKS key
payload: {"sub":"demo-client","aud":"demo-client","nbf":…,"scope":["read"],"iss":"http://127.0.0.1:9000","exp":…,"iat":…,"jti":"09344f9b-…"}
```

| Request | Result |
|---|---|
| Introspect the token (`/oauth2/introspect`) | `{"active":true,"sub":"demo-client",…,"scope":"read",…,"token_type":"Bearer"}` |
| Wrong client secret | `401 {"error":"invalid_client"}` |
| Scope not registered (`admin`) | `400 {"error":"invalid_scope"}` |

A **resource server** (an API) accepts such tokens with `spring-boot-starter-oauth2-resource-server` and `spring.security.oauth2.resourceserver.jwt.issuer-uri=http://127.0.0.1:9000`: it downloads the JWKS and verifies every bearer token's RS256 signature. That's the standard version of the hand-made `JwtFilter` from the JWT part. (Mentioned only, not run here.)

---

## 11. Running

```bash
# Linux / macOS
export GOOGLE_CLIENT_ID=... GOOGLE_CLIENT_SECRET=... GITHUB_CLIENT_ID=... GITHUB_CLIENT_SECRET=...
./mvnw spring-boot:run
```
```bat
:: Command Prompt
set GOOGLE_CLIENT_ID=...
set GOOGLE_CLIENT_SECRET=...
mvnw spring-boot:run
```
```powershell
# PowerShell
$env:GOOGLE_CLIENT_ID = "..."; $env:GOOGLE_CLIENT_SECRET = "..."
.\mvnw spring-boot:run
```

(With the properties written as `${GOOGLE_CLIENT_ID}` etc.) Open `http://localhost:8080` in a browser; OAuth2 login is a browser flow, so curl/Postman only see redirects.

Port 8080 matters: the redirect URI registered at Google/GitHub contains it.

---

## 12. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| Google `Error 400: redirect_uri_mismatch` | Registered URI ≠ `http://localhost:8080/login/oauth2/code/google` | Register the exact URI (scheme, host, port, path) |
| GitHub "The redirect_uri is not associated with this application" | Callback URL wrong | `http://localhost:8080/login/oauth2/code/github` |
| `invalid_client` / `401` from the provider | Wrong client id/secret, or secret revoked | Copy them again / create a new secret |
| `Error 403: access_denied` at Google | App in testing mode, user not a test user | Add the account under test users |
| Back at `/login?error` | Failed exchange, state mismatch, user cancelled (`access_denied`) | Check logs (`logging.level.org.springframework.security=DEBUG`) |
| App fails at startup: `I/O error on GET … /.well-known/openid-configuration` | `issuer-uri` provider not reachable at startup | Start the provider first / check URL |
| `Client id must not be empty` at startup | Registration with no client id (missing env var) | Set the variables |
| Logged in, but `getName()` is a number | Google's name attribute is `sub`, GitHub's is `id` | Read `getAttribute("email")` / `"login"` |
| Logging in as another account doesn't happen | Still signed in at the provider (SSO) | Private window, or log out at the provider |
| Two local apps keep logging each other out | Same host name (`localhost`) on two ports shares cookies | Use `127.0.0.1` for one of them |
| Secrets leaked in Git | Committed `application.properties` | Revoke/rotate the secret; use env vars |

---

## Quick Revision

| Topic | Key point |
|---|---|
| OAuth2 | Delegated authorization: app gets a limited, expiring access token instead of your password |
| OpenID Connect | Authentication on top of OAuth2: scope `openid` → ID token (JWT) + userinfo |
| Roles | Resource owner (user), client (your app), authorization server (Google), resource server (API) |
| Registration | Client id + secret + exact redirect URI `{baseUrl}/login/oauth2/code/{registrationId}` |
| Authorization Code flow | Redirect to provider → user logs in + consents → `code` to redirect URI → client swaps code for tokens server-to-server |
| `state` / `nonce` / PKCE | Stop forged callbacks / ID-token replay / stolen codes |
| Grants | Authorization Code (+PKCE), Client Credentials, Refresh Token; Implicit & Password deprecated |
| Spring setup | `spring-boot-starter-oauth2-client` + `.oauth2Login(Customizer.withDefaults())` + id/secret per provider |
| Built-in providers | Google, GitHub, Facebook, Okta (`CommonOAuth2Provider`); others via `issuer-uri` |
| Filters | `OAuth2AuthorizationRequestRedirectFilter` (`/oauth2/authorization/{id}`), `OAuth2LoginAuthenticationFilter` (`/login/oauth2/code/{id}`) |
| Principal | `OAuth2AuthenticationToken`; `OidcUser` (Google) / `OAuth2User` (GitHub); authorities `OIDC_USER`, `SCOPE_x` |
| Tokens | ID token (who, for the client), access token (what, for APIs, short), refresh token |
| RS256 + JWKS | Provider signs with a private key; public keys at `jwks_uri` |
| Secrets | Never commit; `${ENV_VAR}` placeholders |
| Tested extras | One-time codes, cancelled consent → `access_denied`, remembered consent, SSO, client fails to start without the issuer |

---

## Check Yourself

1. What problem did OAuth2 solve compared with giving an app your password?
<details><summary>Answer</summary>The app no longer gets your password (full, permanent access). It gets a limited (scopes), expiring access token that you can revoke, and the password is only typed at the provider.</details>

2. OAuth2 vs OpenID Connect?
<details><summary>Answer</summary>OAuth2 is about authorization (what an app may access). OIDC adds authentication (who the user is): with scope `openid` the provider returns an ID token (a JWT about the user) and offers a userinfo endpoint. "Login with Google" is OIDC; GitHub login is plain OAuth2.</details>

3. Name the four OAuth2 roles and map them to the lecturer's project.
<details><summary>Answer</summary>Resource owner = the user; client = the Spring Boot app on :8080; authorization server = Google/GitHub; resource server = the provider's API holding the profile data.</details>

4. Walk through the Authorization Code flow.
<details><summary>Answer</summary>App redirects the browser to the provider's authorize endpoint with `response_type=code`, `client_id`, `scope`, `state`, `redirect_uri`; user logs in and consents at the provider; provider redirects to the redirect URI with a `code` and the `state`; the client checks `state` and exchanges the code (plus client secret) for tokens server-to-server; user is logged in.</details>

5. Why is a short code sent through the browser instead of the token itself?
<details><summary>Answer</summary>Browser URLs leak (history, logs, referrers). The code is one-time and short-lived, and useless without the client secret (or PKCE verifier). Tokens travel only server-to-server. Test: reusing a code gave `invalid_grant`.</details>

6. What are `state` and `nonce` for? What happened with a forged `state`?
<details><summary>Answer</summary>`state` ties the callback to the request this client started (prevents CSRF/forged logins); `nonce` goes into the ID token to prevent replay. A callback with `state=forged` was redirected to `/login?error`.</details>

7. What do you need to add to a Spring Boot app for "Login with Google"?
<details><summary>Answer</summary>`spring-boot-starter-oauth2-client` (+ web), a `SecurityFilterChain` with `.oauth2Login(Customizer.withDefaults())` (and authorization rules), and `spring.security.oauth2.client.registration.google.client-id/client-secret`. Spring knows Google's endpoints.</details>

8. Which URL must be registered at Google for the lecturer's app, and where does it come from?
<details><summary>Answer</summary>`http://localhost:8080/login/oauth2/code/google`, from the default template `{baseUrl}/login/oauth2/code/{registrationId}`. It must match exactly, or Google shows `redirect_uri_mismatch`.</details>

9. Compare the redirects Part39 built for Google and GitHub.
<details><summary>Answer</summary>Google: `accounts.google.com/o/oauth2/v2/auth`, scope `openid profile email`, includes a `nonce` (OIDC). GitHub: `github.com/login/oauth/authorize`, scope `read:user`, no nonce (plain OAuth2). Both: `response_type=code`, `client_id`, random `state`, `redirect_uri`.</details>

10. Which filters handle OAuth2 login, and on which URLs?
<details><summary>Answer</summary>`OAuth2AuthorizationRequestRedirectFilter` on `/oauth2/authorization/{registrationId}` (builds the redirect to the provider); `OAuth2LoginAuthenticationFilter` on `/login/oauth2/code/{registrationId}` (handles the callback, exchanges the code, creates the `Authentication`).</details>

11. What's wrong with the lecturer's `application.properties`, and how should it be done?
<details><summary>Answer</summary>Real client secrets are committed to a public repo; anyone can use them. Use placeholders like `${GOOGLE_CLIENT_SECRET}` with environment variables, and revoke any leaked secret.</details>

12. What principal do you get after Google login vs GitHub login, and what does `getName()` return?
<details><summary>Answer</summary>Google: `OidcUser` (`DefaultOidcUser`), name = `sub`. GitHub: `OAuth2User` (`DefaultOAuth2User`), name = `id`. Both inside an `OAuth2AuthenticationToken`. Use attributes (`email`, `login`, `name`) for display.</details>

13. ID token vs access token vs refresh token?
<details><summary>Answer</summary>ID token: a JWT for the client describing the login (`sub`, `aud`, `nonce`, `auth_time`). Access token: presented to APIs, carries scopes, short-lived (5 min in the test). Refresh token: used by the client to get new access tokens without the user.</details>

14. In the local test, what authorities did the logged-in user have, and how could you use them?
<details><summary>Answer</summary>`[OIDC_USER, SCOPE_openid, SCOPE_profile, SCOPE_read]`. Rules like `.requestMatchers("/reports").hasAuthority("SCOPE_read")`.</details>

15. What is `issuer-uri`, and what went wrong when the client started before the auth server?
<details><summary>Answer</summary>The provider's base URL; at startup Spring fetches `{issuer}/.well-known/openid-configuration` to learn all endpoints. With the auth server down, the client failed to start: `I/O error on GET request for "http://127.0.0.1:9000/.well-known/openid-configuration": Connection refused`.</details>

16. Why are the tokens signed with RS256, and where is the key to verify them?
<details><summary>Answer</summary>So anyone (clients, APIs) can verify tokens with the public key without being able to create them. The public keys are at the `jwks_uri` (`/oauth2/jwks`); the token header's `kid` says which key.</details>

17. What happened when the user clicked Cancel on the consent page?
<details><summary>Answer</summary>The auth server redirected to the client callback with `error=access_denied`, and the client sent the user to `/login?error`. No tokens were issued.</details>

18. Why did a later login skip the login form entirely?
<details><summary>Answer</summary>The browser still had a session at the authorization server, so it didn't ask for the password again, and consent was remembered: single sign-on. That's also why "logging out" of your app doesn't log you out of Google.</details>

19. What is the Client Credentials grant, and what did the token contain?
<details><summary>Answer</summary>Machine-to-machine: a service authenticates with its own id/secret, no user. The token had `sub` = `demo-client`, `scope` `["read"]`, `expires_in` 299; a wrong secret gave `invalid_client`, an unregistered scope `invalid_scope`.</details>

20. How do OAuth2, JWT and the session relate in Part39?
<details><summary>Answer</summary>OAuth2/OIDC is the protocol used to log in at Google/GitHub. Google's ID token is a JWT (RS256). After login, Spring keeps the user logged in with a normal session (`JSESSIONID`), not by sending JWTs on each request.</details>
