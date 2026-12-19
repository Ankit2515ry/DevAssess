# JWT (JSON Web Token)

- **Video:** [starts at 43:36:28](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=156988s)
- **Lecturer's code:** [spring6yt](https://github.com/navinreddy20/spring6yt), continuing the Spring Security project ([17_spring_security.md](17_spring_security.md)):

| Folder | Adds |
|---|---|
| `Part36-Spring Security 6 Project Setup for JWT` | jjwt dependencies, `/login` endpoint, `AuthenticationManager` bean, `/login` + `/register` open, a hard-coded sample token |
| `Part37-Spring Security 6 Generating JWT Token` | `JWTService.generateToken(username)`: real signed tokens |
| `Part38-Spring Security 6 Validating JWT Token` | `JwtFilter` reads `Authorization: Bearer …` on every request; `validateToken` |

  Also in [spring6-course](https://github.com/navinreddy20/spring6-course) → `14.1 JWT latest` (same design, 30-minute expiry).

- **Tested here with:** JDK 25, each Part as committed (Spring Boot 3.3.2, Spring Security 6.3.1, **jjwt 0.12.5**), users in a throwaway PostgreSQL 18 (BCrypt users from the Security part), curl. A fixed version (section 12) was built and tested too. All outputs are real.

---

## 1. Why tokens: sessions vs JWT

After the Security part, a client logs in in one of two ways:

| | Session (form login) | HTTP Basic | **JWT** |
|---|---|---|---|
| Login | POST `/login` once | none, password sent on **every** request | POST `/login` once → token |
| Later requests | `JSESSIONID` cookie | `Authorization: Basic base64(user:pass)` | `Authorization: Bearer <token>` |
| Server stores | session per user (memory) | nothing | **nothing** (token is self-contained) |
| Password checked | once | every request (BCrypt each time, ~0.6 s at strength 12) | once |
| Several servers / microservices | need shared sessions | fine | fine: any server with the key can verify |
| Mobile apps, SPAs, APIs | awkward (cookies) | sends the password around | natural fit |

Real numbers from Part38: **login 0.59 s** (BCrypt strength 12), **request with a token 0.014 s** (only an HMAC check).

**Stateless authentication**: the server keeps no session; each request carries proof (the token) that the server can verify with its key.

---

## 2. What a JWT is

**JWT** = JSON Web Token, [RFC 7519](https://www.rfc-editor.org/rfc/rfc7519) (2015). A compact, URL-safe string with three parts separated by dots:

```
eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJuYXZpbiIsImlhdCI6MTc5NzYwMzI5MSwiZXhwIjoxNzk3NjAzMzk5fQ.5odoaUX4O_jRz_LWWU-KDvBhtv1msiXozLNk6hGWYTc
└──── header ──────┘ └──────────────────────── payload ─────────────────────────────┘ └──────────── signature ──────────────┘
```

That is a real token from Part37. Decoded (each part is **Base64URL**: Base64 with `-`/`_` and no `=` padding):

```
part 1 (header):  {"alg":"HS256"}
part 2 (payload): {"sub":"navin","iat":1797603291,"exp":1797603399}
part 3:           5odoaUX4O_jRz_LWWU-KDvBhtv1msiXozLNk6hGWYTc   ← binary signature, not JSON
```

**Signature** = `HMAC-SHA256( base64url(header) + "." + base64url(payload), secretKey )`. Change one character of header or payload and the signature no longer matches.

> **Signed, not encrypted.** Anyone can decode the payload (as above, or on [jwt.io](https://jwt.io)). Never put passwords or secrets in it. The signature only proves **it wasn't changed** and **was issued by someone with the key**. (Encrypted tokens exist: JWE. What's used here is JWS, a signed JWT.)

Decode one yourself:

```bash
# Linux / macOS / Git Bash: payload is part 2
echo 'eyJzdWIiOiJuYXZpbiIsImlhdCI6MTc5NzYwMzI5MSwiZXhwIjoxNzk3NjAzMzk5fQ' | base64 -d
# (add = padding if base64 complains)
```
```powershell
# PowerShell
$p = 'eyJzdWIiOiJuYXZpbiIsImlhdCI6MTc5NzYwMzI5MSwiZXhwIjoxNzk3NjAzMzk5fQ'.Replace('-','+').Replace('_','/')
$p += '=' * ((4 - $p.Length % 4) % 4)
[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($p))
```

**Registered claims** (standard payload fields):

| Claim | Name | Example |
|---|---|---|
| `sub` | subject (who the token is about) | `"navin"` |
| `iat` | issued at (seconds since 1970) | `1797603291` |
| `exp` | expiration time | `1797603399` |
| `nbf` | not before | |
| `iss` | issuer | `"telusko-demo"` |
| `aud` | audience (intended receiver) | `"shop-api"` |
| `jti` | unique token id | (for revocation lists) |

Custom ("private") claims are any other keys, e.g. `"role":"USER"`.

**Algorithms** (`alg` header):

| | HS256 (lecturer) | RS256 / ES256 |
|---|---|---|
| Type | HMAC with a **shared secret** (symmetric) | **Private key signs, public key verifies** (asymmetric) |
| Who can verify | only holders of the secret, who can also create tokens | anyone with the public key, who can't create tokens |
| Use | one app signs and verifies | an auth server issues tokens for many services (OAuth2, Google, Keycloak) |

---

## 3. The flow in this project

```
1. POST /login {"username":"navin","password":"n@123"}       (permitAll)
      UserController → UserService.verify
        → authManager.authenticate(UsernamePasswordAuthenticationToken)   ← BCrypt check via DaoAuthenticationProvider
        → jwtService.generateToken("navin")
   ← 200  eyJhbGciOiJIUzI1NiJ9.eyJzdWIi...                    (the token, as plain text)

2. GET /students   Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...
      JwtFilter (before UsernamePasswordAuthenticationFilter)
        → extract username from token (verifies signature + expiry)
        → load user from DB → validateToken
        → put Authentication into SecurityContextHolder
      AuthorizationFilter: authenticated? yes
   ← 200  [{"id":1,"name":"Navin","marks":60}, ...]
```

The client (Postman, React, mobile app) stores the token and sends it with every request until it expires.

---

## 4. Setup (Part36)

**Dependencies**: Java has no built-in JWT library. The lecturer uses **jjwt** ([github.com/jwtk/jjwt](https://github.com/jwtk/jjwt)), split into three jars:

```xml
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-api</artifactId>          <!-- the API you code against -->
    <version>0.12.5</version>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-impl</artifactId>         <!-- implementation, only needed at runtime -->
    <version>0.12.5</version>
    <scope>runtime</scope>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-jackson</artifactId>      <!-- JSON via Jackson, runtime -->
    <version>0.12.5</version>
    <scope>runtime</scope>
</dependency>
```

(Spring Boot doesn't manage jjwt's version, so it must be written here.)

**SecurityConfig** changes:

```java
@Bean
public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    return http.csrf(customizer -> customizer.disable()).
            authorizeHttpRequests(request -> request
                    .requestMatchers("login", "register").permitAll()     // open endpoints
                    .anyRequest().authenticated()).
            httpBasic(Customizer.withDefaults()).
            sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)).build();
}

@Bean
public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
    return config.getAuthenticationManager();      // expose Spring's manager so our service can call it
}
```

(`"login"` without a slash worked in the test; `"/login"` is the usual spelling.)

**Login endpoint**:

```java
@PostMapping("/login")
public String login(@RequestBody Users user) {
    return service.verify(user);
}
```

```java
@Service
public class UserService {

    @Autowired
    private JWTService jwtService;

    @Autowired
    AuthenticationManager authManager;
    ...
    public String verify(Users user) {
        Authentication authentication = authManager.authenticate(
                new UsernamePasswordAuthenticationToken(user.getUsername(), user.getPassword()));
        if (authentication.isAuthenticated()) {
            return jwtService.generateToken();        // Part36: a hard-coded sample token
        } else {
            return "fail";
        }
    }
}
```

- `authManager.authenticate(...)` runs the same check as a normal login: `DaoAuthenticationProvider` → `MyUserDetailsService` → BCrypt.
- On a wrong password it **throws** `BadCredentialsException`, so the `"fail"` branch never runs. The exception becomes `401`.

Real results (Part36):

| Request | Result |
|---|---|
| `POST /login` navin / n@123 | `200` + the hard-coded jwt.io sample token |
| `POST /login` wrong password | `401` |
| `POST /login` unknown user | `401` |
| `POST /register` without auth | `200`: now open (it needed a login in Part34) |
| `GET /students` with `Bearer <sample token>` | `401`: nothing reads the token yet |

---

## 5. Generating a real token (Part37)

```java
@Service
public class JWTService {

    private String secretkey = "";

    public JWTService() {
        try {
            KeyGenerator keyGen = KeyGenerator.getInstance("HmacSHA256");
            SecretKey sk = keyGen.generateKey();
            secretkey = Base64.getEncoder().encodeToString(sk.getEncoded());
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    public String generateToken(String username) {
        Map<String, Object> claims = new HashMap<>();
        return Jwts.builder()
                .claims()
                .add(claims)
                .subject(username)
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + 60 * 60 * 30))
                .and()
                .signWith(getKey())
                .compact();
    }

    private SecretKey getKey() {
        byte[] keyBytes = Decoders.BASE64.decode(secretkey);
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
```

- `KeyGenerator.getInstance("HmacSHA256")` (JDK, `javax.crypto`) makes a random 256-bit key. It's stored as a Base64 string and turned back into a `SecretKey` by `Keys.hmacShaKeyFor`.
- `Jwts.builder()`: `.claims()` opens the claims section, `.add(map)` adds custom claims, `.subject/.issuedAt/.expiration` set registered claims, `.and()` returns to the builder, `.signWith(key)` picks HS256 from the key size, `.compact()` produces `header.payload.signature`.
- jjwt **0.12** API. Older tutorials use 0.11: `setSubject`, `setIssuedAt`, `setExpiration`, `signWith(key, SignatureAlgorithm.HS256)`, `parserBuilder().setSigningKey(...)`. Those are deprecated in 0.12.

Real token (decoded in section 2): `{"sub":"navin","iat":1797603291,"exp":1797603399}`.

### Bug 1: the token lasts 108 seconds

`new Date(long)` takes **milliseconds**. `60 * 60 * 30 = 108,000` ms = **108 seconds** (1.8 minutes), not 30 minutes or 30 hours. The real token shows `exp - iat = 108`. In Part38 a token was rejected after 112 s with:

```
io.jsonwebtoken.ExpiredJwtException: JWT expired 4777 milliseconds ago at 2026-12-18T14:17:16.000Z. Current time: 2026-12-18T14:17:20.777Z. Allowed clock skew: 0 milliseconds.
```

The course repo uses `1000 * 60 * 30` = 30 minutes. Write units clearly: `Duration.ofMinutes(30).toMillis()`.

### Bug 2: a new key on every start

The key is generated in the constructor, so every restart creates a new key and **every issued token becomes invalid** (users are logged out). Tested: a token that worked → app restarted → same token `401`, log `SignatureException: JWT signature does not match locally computed signature`. With several server instances, each would have a different key and reject the others' tokens. Fix: load the key from configuration (section 12).

In Part37 the token is created but nothing checks it yet: `GET /students` with the token → `401` (HTTP Basic still works).

---

## 6. Validating the token on each request (Part38)

### The filter

```java
@Component
public class JwtFilter extends OncePerRequestFilter {

    @Autowired
    private JWTService jwtService;

    @Autowired
    ApplicationContext context;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");
        String token = null;
        String username = null;

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            token = authHeader.substring(7);                          // after "Bearer "
            username = jwtService.extractUserName(token);
        }

        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            UserDetails userDetails = context.getBean(MyUserDetailsService.class).loadUserByUsername(username);
            if (jwtService.validateToken(token, userDetails)) {
                UsernamePasswordAuthenticationToken authToken =
                        new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);   // the user is now logged in for this request
            }
        }

        filterChain.doFilter(request, response);                       // always continue the chain
    }
}
```

- **`OncePerRequestFilter`** (Spring, since 1.x): a filter guaranteed to run once per request.
- No `Authorization: Bearer` header → does nothing, so later rules give 401 (or HTTP Basic can still log in).
- Valid token → an `Authentication` (principal, **no credentials**, authorities) goes into the `SecurityContextHolder` for this request only (stateless). `AuthorizationFilter` then sees an authenticated user.
- `context.getBean(MyUserDetailsService.class)` loads the user from the DB on every request, so a deleted user's token stops working (tested).

Register it in the chain:

```java
@Autowired
private JwtFilter jwtFilter;

@Bean
public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    return http.csrf(customizer -> customizer.disable()).
            authorizeHttpRequests(request -> request
                    .requestMatchers("login", "register").permitAll()
                    .anyRequest().authenticated()).
            httpBasic(Customizer.withDefaults()).
            sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)   // run our filter early
            .build();
}
```

`addFilterBefore(filter, X.class)` places our filter in the security chain before `X`. Also available: `addFilterAfter`, `addFilterAt`.

### Reading the claims

```java
public String extractUserName(String token) {
    return extractClaim(token, Claims::getSubject);
}

private <T> T extractClaim(String token, Function<Claims, T> claimResolver) {
    final Claims claims = extractAllClaims(token);
    return claimResolver.apply(claims);
}

private Claims extractAllClaims(String token) {
    return Jwts.parser()
            .verifyWith(getKey())          // key to check the signature
            .build()
            .parseSignedClaims(token)      // verifies signature AND expiry; throws if invalid
            .getPayload();
}

public boolean validateToken(String token, UserDetails userDetails) {
    final String userName = extractUserName(token);
    return (userName.equals(userDetails.getUsername()) && !isTokenExpired(token));
}

private boolean isTokenExpired(String token) {
    return extractExpiration(token).before(new Date());
}

private Date extractExpiration(String token) {
    return extractClaim(token, Claims::getExpiration);
}
```

`extractClaim` takes a `Function<Claims, T>` (`java.util.function`, Java 8): "how to get one value out of the claims". The path from long form to short:

```java
// 1. Anonymous class
String name = extractClaim(token, new Function<Claims, String>() {
    @Override
    public String apply(Claims claims) {
        return claims.getSubject();
    }
});

// 2. Lambda
String name = extractClaim(token, claims -> claims.getSubject());

// 3. Method reference (lecturer)
String name = extractClaim(token, Claims::getSubject);
Date exp    = extractClaim(token, Claims::getExpiration);
String role = extractClaim(token, c -> c.get("role", String.class));   // a custom claim
```

Generic `<T>` lets the same method return a `String`, a `Date`, or anything else.

Note: `parseSignedClaims` already rejects an expired token with `ExpiredJwtException`, so `isTokenExpired` never actually sees an expired token. It's harmless double-checking.

---

## 7. Part38 results

Login, then use the token:

| Request | Result |
|---|---|
| `POST /login` navin / n@123 | token, payload `{"sub":"navin","iat":1797603328,"exp":1797603436}` |
| `GET /students` + `Bearer <token>` | `200 [{"id":1,"name":"Navin","marks":60},{"id":2,"name":"Kiran","marks":65}]` |
| `GET /` + token | `200 Welcome to Telusko …` |
| `POST /students` + token (CSRF disabled) | `200 {"id":3,"name":"Harsh","marks":70}` |
| No `Authorization` header | `401` |
| Token without the `Bearer ` prefix | `401` |
| HTTP Basic `-u navin:n@123` | `200` (Basic is still enabled) |

Attacks and bad tokens (all rejected):

| Token | Result | Exception in the log |
|---|---|---|
| Payload changed `sub: navin → harsh`, old signature | `401` | `SignatureException: JWT signature does not match locally computed signature. JWT validity cannot be asserted and should not be trusted.` |
| `{"alg":"none"}` header, no signature | `401` | `UnsupportedJwtException: Unsecured JWSs (those with an 'alg' (Algorithm) header value of 'none') are disallowed by default …` |
| `abc.def` | `401` | `MalformedJwtException: Invalid compact JWT string: Compact JWSs must contain exactly 2 period characters …` |
| Token from Part37 (signed with another key) | `401` | `SignatureException` |
| Valid token, user then deleted from DB | `401` | `UsernameNotFoundException: user not found` |
| Valid token after 112 s | `401` | `ExpiredJwtException: JWT expired 4777 milliseconds ago …` |
| Valid token after an app restart | `401` | `SignatureException` (new key) |

The tampering test is the core idea: you can **read** and even **edit** the payload, but without the key you can't produce a matching signature.

The `alg: none` test matters: some old libraries trusted the header's `alg` and accepted unsigned tokens. jjwt 0.12 refuses them by default.

---

## 8. How failures are handled (and why it's messy)

The rejections above all ended as 401, but not cleanly:

```
ERROR ... o.a.c.c.C.[.[.[/].[dispatcherServlet] : Servlet.service() for servlet [dispatcherServlet] in context with path [] threw exception
io.jsonwebtoken.security.SignatureException: JWT signature does not match ...
```

`extractUserName` **throws** inside the filter. Nothing catches it, so it travels up as a server error (an ERROR log line with a full stack trace for every bad token: 5 in this test run). The container forwards to `/error`, which is secured and anonymous → 401. So the client gets the right status by accident, the logs fill with stack traces, and there's no message saying *why*.

Better: catch `JwtException` in the filter and answer 401 yourself (section 12).

---

## 9. Where tokens live and how they end

**Client storage**:

| Where | Risk |
|---|---|
| `localStorage` / JS memory | Readable by any script on the page (XSS steals it) |
| `HttpOnly` cookie | JS can't read it; but cookies are sent automatically, so CSRF protection is needed again |

**Logout / revocation**: a JWT stays valid until `exp`; the server has nothing to delete. Options:

- **Short-lived access tokens** (5–30 min) + a **refresh token** (long-lived, stored server-side, can be revoked) to get new access tokens.
- A **denylist** of revoked token ids (`jti`) checked in the filter (brings back some server state).
- Change the key (logs **everyone** out, as the restart test showed).
- Re-load the user on each request (the lecturer does this), so disabling/deleting a user blocks their tokens.

**Key rules**:

- HS256 keys must be **≥ 256 bits (32 bytes)**. jjwt enforces it (tested): `Keys.hmacShaKeyFor("mysecret".getBytes())` → `WeakKeyException: The specified key byte array is 64 bits which is not secure enough for any JWT HMAC-SHA algorithm … MUST have a size >= 256 bits`.
- Keep the key out of source control: environment variable or secret store, e.g. `jwt.secret=${JWT_SECRET}`.
- Always use HTTPS: anyone who sees a token can use it until it expires.

**Alternative**: Spring Security has built-in JWT support as an OAuth2 *resource server* (`spring-boot-starter-oauth2-resource-server`, `http.oauth2ResourceServer(o -> o.jwt(...))`), usually with tokens issued by an auth server (Keycloak, Auth0, Google). The hand-written filter here teaches what that does underneath. (Mentioned only, not run here.)

---

## 10. Sending a JWT

```bash
# Linux / macOS / Git Bash
TOKEN=$(curl -s -H "Content-Type: application/json" -d '{"username":"navin","password":"n@123"}' http://localhost:8080/login)
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/students
```
```bat
:: Command Prompt
curl -s -H "Content-Type: application/json" -d "{\"username\":\"navin\",\"password\":\"n@123\"}" http://localhost:8080/login
:: copy the printed token, then:
set TOKEN=eyJhbGciOiJIUzI1NiJ9....
curl -H "Authorization: Bearer %TOKEN%" http://localhost:8080/students
```
```powershell
# PowerShell
$token = Invoke-RestMethod -Method Post -Uri http://localhost:8080/login -ContentType 'application/json' -Body '{"username":"navin","password":"n@123"}'
Invoke-RestMethod -Uri http://localhost:8080/students -Headers @{ Authorization = "Bearer $token" }
```

**Postman**: POST `/login` with raw JSON body → copy the response. Then on any request: Authorization tab → *Bearer Token* → paste. (Postman adds `Authorization: Bearer …`.)

---

## 11. Register → login → use (end to end)

```bash
curl -H "Content-Type: application/json" -d '{"id":20,"username":"ravi","password":"r@123"}' http://localhost:8080/register   # open since Part36
TOKEN=$(curl -s -H "Content-Type: application/json" -d '{"username":"ravi","password":"r@123"}' http://localhost:8080/login)
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/students
```

All three worked in the test (then `ravi` was deleted from the DB, and his still-valid token got `401`).

---

## 12. A fixed version (tested)

Changes to a copy of Part38:

```properties
# application.properties  (in real projects: jwt.secret=${JWT_SECRET})
jwt.secret=<Base64 of 32 random bytes>       # e.g. from:  openssl rand -base64 32
jwt.expiration-ms=1800000                     # 30 minutes
```

PowerShell key generation: `[Convert]::ToBase64String((1..32 | % { Get-Random -Max 256 }) -as [byte[]])`. (`Get-Random` isn't a cryptographic generator; `openssl rand -base64 32` or Git Bash `head -c 32 /dev/urandom | base64` are better.)

```java
@Service
public class JWTService {

    private final SecretKey key;
    private final long expirationMs;

    public JWTService(@Value("${jwt.secret}") String secret,
                      @Value("${jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));   // same key after every restart
        this.expirationMs = expirationMs;
    }

    public String generateToken(String username, Map<String, Object> extraClaims) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .claims(extraClaims)
                .subject(username)
                .issuer("telusko-demo")
                .issuedAt(new Date(now))
                .expiration(new Date(now + expirationMs))
                .signWith(key)
                .compact();
    }

    /** Verifies signature, expiry and issuer; throws JwtException if invalid. */
    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).requireIssuer("telusko-demo").build()
                .parseSignedClaims(token).getPayload();
    }

    public boolean isValidFor(Claims claims, UserDetails user) {
        return claims.getSubject().equals(user.getUsername());   // expiry already checked by parse()
    }
}
```

```java
@Component
public class JwtFilter extends OncePerRequestFilter {

    private final JWTService jwtService;
    private final ApplicationContext context;

    public JwtFilter(JWTService jwtService, ApplicationContext context) {
        this.jwtService = jwtService;
        this.context = context;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);           // no token: let other filters / rules decide
            return;
        }
        String token = header.substring(7);
        try {
            Claims claims = jwtService.parse(token);     // parse once
            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                UserDetails user = context.getBean(MyUserDetailsService.class).loadUserByUsername(claims.getSubject());
                if (jwtService.isValidFor(claims, user)) {
                    var auth = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
                    auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            }
        } catch (ExpiredJwtException e) {
            reject(response, "token expired");
            return;
        } catch (JwtException | UsernameNotFoundException e) {
            reject(response, "invalid token");
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, String msg) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + msg + "\"}");
    }
}
```

Plus: `UserService.verify` calls `generateToken(user.getUsername(), Map.of("role", "USER"))`, `/login` returns `Map.of("token", …)` (JSON), and the matchers are `"/login", "/register"`.

Real results:

```
1 login: {"token":"eyJhbGciOiJIUzI1NiJ9.eyJyb2xlIjoiVVNFUiIsInN1YiI6Im5hdmluIiwiaXNzIjoidGVsdXNrby1kZW1vIiwi..."}
  payload: {"role":"USER","sub":"navin","iss":"telusko-demo","iat":1797603551,"exp":1797605351}   ← 1800 s = 30 min
2 /students with token:      200
3 garbage token:             {"error":"invalid token"} [401]
4 Part37 token (other key):  {"error":"invalid token"} [401]
5 ERROR lines in the log:    0
6 same token after restart:  200                                   ← key from config
7 2-second token (--jwt.expiration-ms=2000): 200, after 3 s → {"error":"token expired"} [401]
8 wrong password at /login:  401
9 ERROR lines in the log:    0
```

Further steps for production: refresh tokens, roles from the token (`claims.get("role")`) mapped to authorities, a proper `AuthenticationEntryPoint` for JSON errors, and turning off `httpBasic` once JWT is the only login.

---

## 13. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| Token "expires" after ~2 minutes | `60 * 60 * 30` treated as ms = 108 s | `1000L * 60 * 30` / `Duration.ofMinutes(30).toMillis()` |
| All tokens invalid after a restart / on another server | Key generated in the constructor | Fixed key from config/env |
| `401` with a valid-looking token | Missing `Bearer ` prefix, wrong header, expired, other key | Check the header; decode the token; check `exp` |
| `401` on `/login` itself | Not in `permitAll`, or wrong credentials | `.requestMatchers("/login", "/register").permitAll()` |
| `SignatureException: JWT signature does not match` | Tampered token or different key | Use the issuing server's key |
| `ExpiredJwtException` | `exp` passed | Log in again / refresh token |
| `MalformedJwtException … exactly 2 period characters` | Not a JWT (or truncated when copied) | Copy the whole token |
| `UnsupportedJwtException … 'alg' … 'none'` | Unsigned token | Rejected by design |
| `WeakKeyException … >= 256 bits` | HMAC key shorter than 32 bytes | Use 32+ random bytes |
| `DecodingException` / `IllegalArgumentException` building the key | `jwt.secret` isn't valid Base64 | Store the key Base64-encoded |
| Stack traces (`ERROR … Servlet.service()`) for each bad token | Exceptions not caught in the filter | Catch `JwtException`, return 401 |
| `UnknownClassException: Unable to load class named [io.jsonwebtoken.impl...]` at runtime | `jjwt-impl` / `jjwt-jackson` missing | Add both runtime jars |
| Old code `setSubject`, `parserBuilder()` deprecated | jjwt 0.11 API | 0.12: `subject()`, `parser().verifyWith().build().parseSignedClaims()` |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Why JWT | Stateless: log in once, send `Authorization: Bearer <token>`; no server session, no password per request |
| Structure | `header.payload.signature`, each Base64URL; header `{"alg":"HS256"}` |
| Signed, not encrypted | Anyone can read the payload; signature detects changes |
| Claims | `sub`, `iat`, `exp`, `iss`, `aud`, `nbf`, `jti` + custom (`role`) |
| HS256 vs RS256 | Shared secret vs private/public key pair |
| jjwt | `jjwt-api` (compile) + `jjwt-impl` + `jjwt-jackson` (runtime), 0.12.5 |
| Login | `/login` permitAll → `AuthenticationManager.authenticate` → `generateToken`; bad password → 401 |
| `AuthenticationManager` bean | `config.getAuthenticationManager()` from `AuthenticationConfiguration` |
| Generate | `Jwts.builder().subject().issuedAt().expiration().signWith(key).compact()` |
| Parse | `Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload()`: checks signature + expiry |
| `extractClaim` | `Function<Claims,T>`: anonymous class → lambda → `Claims::getSubject` |
| `JwtFilter` | `OncePerRequestFilter`; reads Bearer token, sets `SecurityContextHolder`; `addFilterBefore(..., UsernamePasswordAuthenticationFilter.class)` |
| Lecturer bugs | Expiry 108 s (ms); key regenerated each start; exceptions uncaught (ERROR logs) |
| Attacks tested | Tampered payload, `alg:none`, garbage, other key, deleted user, expired: all 401 |
| Key size | HS256 ≥ 32 bytes (`WeakKeyException`) |
| Logout | Can't revoke a JWT: short expiry + refresh token, denylist, re-check user |
| Storage | `localStorage` (XSS risk) vs `HttpOnly` cookie (CSRF needed) |

---

## Check Yourself

1. What problem does a JWT solve compared with sessions and HTTP Basic?
<details><summary>Answer</summary>Sessions need server-side state (a problem with many servers). Basic sends the password on every request and re-checks BCrypt each time (~0.6 s here). JWT: the password is checked once at login; afterwards a signed, self-contained token is sent and verified cheaply (14 ms here) with no server-side state.</details>

2. What are the three parts of a JWT, and how are they encoded?
<details><summary>Answer</summary>Header (`{"alg":"HS256"}`), payload (claims, e.g. `{"sub":"navin","iat":…,"exp":…}`) and signature. Header and payload are Base64URL-encoded JSON; the signature is Base64URL of HMAC-SHA256(header.payload, key). Joined with dots.</details>

3. Is the payload secret? What does the signature guarantee?
<details><summary>Answer</summary>No: anyone can Base64-decode it, so never put secrets in it. The signature guarantees integrity and origin: it was created by someone with the key, and it hasn't been changed.</details>

4. Explain `sub`, `iat`, `exp`, `iss`. Which ones did the lecturer's token contain?
<details><summary>Answer</summary>`sub` = subject (username), `iat` = issued-at time, `exp` = expiry time (both in seconds since 1970), `iss` = issuer. The lecturer's token had `sub`, `iat`, `exp`.</details>

5. HS256 vs RS256?
<details><summary>Answer</summary>HS256 uses one shared secret to sign and verify (whoever can verify can also create tokens). RS256/ES256 sign with a private key and verify with a public key, so services can verify without being able to issue tokens. Used by OAuth2 providers.</details>

6. Why are there three jjwt dependencies, and why are two of them `runtime`?
<details><summary>Answer</summary>`jjwt-api` holds the interfaces you compile against; `jjwt-impl` (implementation) and `jjwt-jackson` (JSON serialization) are loaded at runtime, so your code can't depend on internals by accident.</details>

7. Why does the project need an `AuthenticationManager` bean, and what happens on a wrong password at `/login`?
<details><summary>Answer</summary>The login endpoint must check credentials itself before issuing a token; `AuthenticationConfiguration.getAuthenticationManager()` exposes Spring's manager (with the `DaoAuthenticationProvider` + BCrypt). A wrong password makes `authenticate` throw `BadCredentialsException` → 401 (the `"fail"` branch never runs).</details>

8. Why must `/login` and `/register` be `permitAll()`?
<details><summary>Answer</summary>A client has no token before logging in or registering. If they required authentication, nobody could get a token (in Part34 even `/register` returned 401).</details>

9. Walk through `Jwts.builder()...compact()` in Part37.
<details><summary>Answer</summary>`claims().add(map)` adds custom claims, `subject(username)`, `issuedAt(now)`, `expiration(now + …)`, `and()` back to the builder, `signWith(key)` (HS256 for a 256-bit HMAC key), `compact()` builds the `header.payload.signature` string.</details>

10. The token's `exp - iat` was 108. Why, and how should it be written?
<details><summary>Answer</summary>`new Date(long)` uses milliseconds; `60 * 60 * 30 = 108,000` ms = 108 s. For 30 minutes: `1000L * 60 * 30` or `Duration.ofMinutes(30).toMillis()` (the course repo uses `1000*60*30`).</details>

11. What happened to a valid token after restarting Part38, and why?
<details><summary>Answer</summary>It was rejected (401, `SignatureException`). The constructor generates a new random key at each start, so old signatures no longer match. Load a fixed key from configuration (the fixed version kept working after restart).</details>

12. What does `JwtFilter` do, step by step?
<details><summary>Answer</summary>Reads `Authorization`; if it starts with `Bearer `, takes the token, extracts the username (verifying signature + expiry), loads the user from the DB, validates the token, and if valid puts a `UsernamePasswordAuthenticationToken` (principal, no credentials, authorities) into the `SecurityContextHolder`. Always continues the chain.</details>

13. Why `addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)`?
<details><summary>Answer</summary>The token must be checked and the user set in the `SecurityContext` before the authorization check runs. Placing it early in the security chain ensures `AuthorizationFilter` sees an authenticated user.</details>

14. Rewrite `extractClaim(token, Claims::getSubject)` as an anonymous class and as a lambda. Why is `extractClaim` generic?
<details><summary>Answer</summary>Anonymous: `extractClaim(token, new Function<Claims, String>() { public String apply(Claims c) { return c.getSubject(); } })`. Lambda: `extractClaim(token, c -> c.getSubject())`. `<T>` lets one method return different types: `String` subject, `Date` expiration, custom claims.</details>

15. Someone decodes their token, changes `"sub":"navin"` to `"harsh"`, and re-encodes it. What happens?
<details><summary>Answer</summary>The signature no longer matches the payload: `SignatureException: JWT signature does not match locally computed signature`, so 401. Without the key they can't create a valid signature.</details>

16. What is the `alg: none` attack, and how did jjwt react?
<details><summary>Answer</summary>A token claiming no signature (`{"alg":"none"}`), hoping the server trusts the header and skips verification. jjwt 0.12 refuses: `UnsupportedJwtException: Unsecured JWSs ... are disallowed by default`, so 401.</details>

17. The bad tokens all got 401, so why do the notes call the lecturer's error handling messy?
<details><summary>Answer</summary>The exceptions aren't caught in the filter. Each bad token logs an ERROR with a stack trace (`Servlet.service() ... threw exception`), and 401 only appears because the request is forwarded to the secured `/error` as anonymous. The client gets no reason. Catching `JwtException` and writing 401 + a message is cleaner (0 ERROR lines in the fixed version).</details>

18. Why does a deleted user's unexpired token stop working in this project? Would it with a pure-token design?
<details><summary>Answer</summary>The filter loads the user from the database on every request; `loadUserByUsername` throws `UsernameNotFoundException`, so 401. A design that trusted only the token's claims would accept it until `exp`.</details>

19. How can you "log out" a JWT?
<details><summary>Answer</summary>You can't delete it on the server. Use short-lived access tokens with refresh tokens (revocable), a denylist of token ids (`jti`), re-checking the user per request, or rotating the key (logs everyone out). The client should also discard it.</details>

20. What's the minimum HMAC key size for HS256, and what happens with `"mysecret"`?
<details><summary>Answer</summary>256 bits (32 bytes), per RFC 7518. `Keys.hmacShaKeyFor("mysecret".getBytes())` throws `WeakKeyException: The specified key byte array is 64 bits which is not secure enough ...`.</details>

21. Where should a browser app keep the token, and what are the trade-offs?
<details><summary>Answer</summary>`localStorage`/memory: easy, but any injected script (XSS) can steal it. `HttpOnly` cookie: JS can't read it, but cookies are sent automatically, so CSRF protection is needed again. Either way, use HTTPS and short expiry.</details>

22. List the changes in the fixed version and the test that proves each.
<details><summary>Answer</summary>Key from `jwt.secret`: token still valid after restart (200). Expiry from `jwt.expiration-ms` (30 min): `exp - iat = 1800`; a 2-second setting gave `{"error":"token expired"}`. Catching `JwtException` in the filter: `{"error":"invalid token"}` 401 and 0 ERROR log lines. `iss` claim + `requireIssuer`, a `role` claim, JSON `/login` response.</details>
