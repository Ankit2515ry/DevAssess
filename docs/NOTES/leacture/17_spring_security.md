# Spring Security

- **Video:** [starts at 41:40:32](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=150032s)
- **Lecturer's code:** [spring6yt](https://github.com/navinreddy20/spring6yt), Spring Boot 3.3.2 → **Spring Security 6.3.1**:

| Folder | Adds |
|---|---|
| `Part29-Spring Security 6 Getting Started` | `spring-boot-starter-security`; everything is locked by default |
| `Part30-Spring Security 6 Custom Login` | Own username/password in `application.properties`; session id |
| `Part31-Spring Security 6 CSRF Token` | `StudentController` with POST; `/csrf-token` endpoint |
| `Part32-Spring Security 6 Custom Configuration` | `SecurityConfig` with a `SecurityFilterChain` bean (CSRF off, HTTP Basic, stateless) |
| `Part33-Spring Security 6 Verfiy User from Database` | Users from PostgreSQL: `AuthenticationProvider`, `UserDetailsService`, `UserPrincipal` |
| `Part34-Spring Security 6 Bcrypt Password Encoder` | BCrypt hashing; `/register` endpoint |

  The same material in more steps (including a "Without Lambda" config) is in [spring6-course](https://github.com/navinreddy20/spring6-course) → `12 Spring security latest`.

- **Tested here with:** JDK 25, each Part as committed (Part33/34 on a throwaway PostgreSQL 18), with curl. An extra demo (sections 12–15) covers roles, method security and 401 vs 403, and was also compiled and run on **Spring Boot 4.2.1 / Spring Security 7.2.1**, which is what start.spring.io gives today. All outputs are real.

---

## 1. Security basics

| Term | Question it answers | Example | HTTP status when it fails |
|---|---|---|---|
| **Authentication** | *Who are you?* | username + password, token, Google login | **401 Unauthorized** (really "unauthenticated") |
| **Authorization** | *What are you allowed to do?* | only ADMIN may delete | **403 Forbidden** |
| Principal | the logged-in user | `kiran` | |
| Authority / role | a permission | `ROLE_ADMIN`, `READ_REPORTS` | |
| Credentials | proof of identity | password (erased after login) | |

**Spring Security** (started 2003 as "Acegi Security", part of Spring since 2008) handles both, plus protection against common attacks (CSRF, session fixation, clickjacking).

| Spring Boot | Spring Security |
|---|---|
| 3.3.x (the lecturer) | 6.3 |
| 4.x (start.spring.io today) | 7.x |

Docs: [docs.spring.io/spring-security/reference](https://docs.spring.io/spring-security/reference/).

---

## 2. How it works: a chain of filters

Spring Security is a set of **servlet filters** (see [08_servlets_jsp.md](08_servlets_jsp.md)): they run **before** the `DispatcherServlet`, so a request that fails security never reaches your controller.

```
HTTP request
   │
   ▼
Tomcat filter chain
   └─ DelegatingFilterProxy ("springSecurityFilterChain")
        └─ FilterChainProxy
             └─ SecurityFilterChain   ← the list of security filters (your SecurityConfig builds this)
                  CsrfFilter → … → UsernamePasswordAuthenticationFilter → BasicAuthenticationFilter
                  → … → ExceptionTranslationFilter → AuthorizationFilter
   │ (only if allowed)
   ▼
DispatcherServlet → your @RestController
```

The real filter list for the default setup (Part30, logged with `logging.level.org.springframework.security.web.DefaultSecurityFilterChain=DEBUG`):

```
DisableEncodeUrlFilter
WebAsyncManagerIntegrationFilter
SecurityContextHolderFilter            ← loads the SecurityContext (e.g. from the session)
HeaderWriterFilter                     ← adds security headers (section 15)
CorsFilter
CsrfFilter                             ← checks CSRF tokens on POST/PUT/DELETE
LogoutFilter                           ← handles POST /logout
UsernamePasswordAuthenticationFilter   ← handles the login form POST /login
DefaultLoginPageGeneratingFilter       ← GET /login page
DefaultLogoutPageGeneratingFilter      ← GET /logout page
BasicAuthenticationFilter             ← reads "Authorization: Basic ..." header
RequestCacheAwareFilter                ← remembers the page you wanted before login
SecurityContextHolderAwareRequestFilter
AnonymousAuthenticationFilter          ← if nobody logged in, sets an "anonymous" user
ExceptionTranslationFilter             ← turns security exceptions into 401 / 403 / redirect to login
AuthorizationFilter                    ← finally: is this user allowed this URL?
```

**Authentication** inside those filters:

```
Filter (form login / basic) builds  UsernamePasswordAuthenticationToken(username, password)
        │
        ▼
AuthenticationManager (ProviderManager)
        │ asks each
        ▼
AuthenticationProvider  (DaoAuthenticationProvider)
        │ 1. userDetailsService.loadUserByUsername(username)  → UserDetails (username, hashed password, authorities, enabled…)
        │ 2. passwordEncoder.matches(rawPassword, storedHash)
        ▼
success → Authentication (principal + authorities, credentials erased)
        → stored in SecurityContextHolder (a ThreadLocal) → controllers can read it
failure → 401
```

You customise the pieces: **`SecurityFilterChain`** (which filters/rules), **`UserDetailsService`** (where users come from), **`PasswordEncoder`** (how passwords are checked), **`AuthenticationProvider`** (ties the last two together).

---

## 3. Adding Spring Security: everything is locked (Part29)

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-security</artifactId>
</dependency>
```

```java
@RestController
public class HelloController {
    @GetMapping("/")
    public String greet() {
        return "Welcome to Telusko";
    }
}
```

Just adding the dependency, with no other code, Spring Boot:

- protects **every** URL,
- creates one user **`user`** with a random password printed at startup:

```
Using generated security password: 77d65c42-915b-4bc4-8295-983e08f3d31f
This generated password is for development use only. Your security configuration must be updated before running your application in production.
```

- turns on a login form, logout page, HTTP Basic, CSRF protection, session fixation protection and security headers.

Real behaviour:

| Request | Response |
|---|---|
| `curl /` (no login) | `401` + `WWW-Authenticate: Basic realm="Realm"` |
| Browser-like `GET /` (`Accept: text/html`) | `302` → `Location: /login` (and a `JSESSIONID` cookie, so it can return you to `/` afterwards) |
| `GET /login` | HTML form with `username`, `password` and a hidden **`_csrf`** field |
| `POST /login` (username, password, `_csrf`) | `302` → `/`, new `JSESSIONID` cookie |
| `GET /` with that cookie | `Welcome to Telusko` |
| `POST /login` with a wrong password | `302` → `/login?error` ("Bad credentials" on the page) |
| `POST /login` **without** `_csrf` | `401` (section 6 explains why not 403) |
| `curl -u user:<password> /` (HTTP Basic) | `Welcome to Telusko` |
| `curl -u user:bad /` | `401` |
| `GET /logout` | Page "Are you sure you want to log out?" with a POST form |

So the default gives **two** ways to log in:

| | Form login | HTTP Basic |
|---|---|---|
| How | HTML page, POST `/login` | Header `Authorization: Basic base64(user:password)` on **every** request |
| State | Session cookie `JSESSIONID` after login | None needed (sent each time) |
| Used by | Browsers | Postman, curl, other programs |
| Logout | `POST /logout` | Not really (close the browser / stop sending) |

`Basic` is only Base64, **not encryption**: `echo bmF2aW46dGVsdXNrbw== | base64 -d` → `navin:telusko`. Always use HTTPS in real apps.

---

## 4. Your own user in properties (Part30)

```properties
spring.security.user.name=navin
spring.security.user.password=telusko
```

Now no password is generated (`generated security password` count in the log: 0), `navin/telusko` works, and `user` is gone (`401`).

Good only for quick tests: one user, plain text in a file. Sections 9–11 replace it.

---

## 5. Sessions and the session id (Part30)

```java
@GetMapping("/")
public String greet(HttpServletRequest request) {
    return "Welcome to Telusko " + request.getSession().getId();
}
```

HTTP is stateless. After a form login the server keeps the login in an **`HttpSession`** and gives the browser a cookie **`JSESSIONID`** that identifies it. Every later request sends the cookie back.

Real run:

```
cookie before login: C21088BFDC4F4302B63DAAE09E59B4FC
cookie after login:  22FE9DB9593E4CD123FCCC640C874C83     ← changed at login
GET / #1: Welcome to Telusko 22FE9DB9593E4CD123FCCC640C874C83
GET / #2: Welcome to Telusko 22FE9DB9593E4CD123FCCC640C874C83   ← same session
basic #1: Welcome to Telusko 5BB204289B8D1B4618937E8F5288F515
basic #2: Welcome to Telusko 45B8F547DEF3B28AC8C987C419288A6E   ← curl doesn't keep cookies: new session each time
```

- The id **changes at login**: **session fixation protection**. An attacker who planted a known session id before login can't use it after.
- Logging out invalidates the session.
- The cookie is `HttpOnly` (JavaScript can't read it).

---

## 6. CSRF (Part31)

**CSRF (Cross-Site Request Forgery)**: you're logged into `bank.com` (browser holds the session cookie). You visit `evil.com`, whose page contains:

```html
<form action="https://bank.com/transfer" method="POST">
  <input type="hidden" name="to" value="attacker"><input type="hidden" name="amount" value="50000">
</form>
<script>document.forms[0].submit()</script>
```

The browser **automatically attaches bank.com's cookie**, so the bank sees a valid logged-in request.

**Defence: a CSRF token.** The server gives each session a secret random token and requires it on every state-changing request (POST, PUT, PATCH, DELETE). `evil.com` can't read it (same-origin policy), so its forged request has no valid token → rejected. GET, HEAD, OPTIONS, TRACE are not checked (they must not change data).

The lecturer's controller:

```java
@RestController
public class StudentController {

    private List<Student> students = new ArrayList<>(List.of(
            new Student(1, "Navin", 60),
            new Student(2, "Kiran", 65)));

    @GetMapping("/students")
    public List<Student> getStudents() {
        return students;
    }

    @GetMapping("/csrf-token")
    public CsrfToken getCsrfToken(HttpServletRequest request) {
        return (CsrfToken) request.getAttribute("_csrf");
    }

    @PostMapping("/students")
    public Student addStudent(@RequestBody Student student) {
        students.add(student);
        return student;
    }
}
```

Real results (HTTP Basic `navin/telusko`):

| Request | Result |
|---|---|
| `GET /students` | `[{"id":1,"name":"Navin","marks":60},{"id":2,"name":"Kiran","marks":65}]` |
| `POST /students` without a token | **`401`** + `WWW-Authenticate: Basic` (correct password!) |
| `GET /csrf-token` | `{"parameterName":"_csrf","token":"UUmFJmEj5ymQ58…","headerName":"X-CSRF-TOKEN"}` |
| `POST /students` + header `X-CSRF-TOKEN: <token>` + the **same session cookie** | `200 {"id":3,"name":"Harsh","marks":70}` |
| Same token, **no** session cookie | `401` |
| Wrong token + cookie | `401` |

- The token is stored **in the session**, so the POST must come with the same `JSESSIONID`. In Postman, cookies are kept automatically; with curl use `-c`/`-b` cookie files.
- The token value changes on every call (it's masked against the "BREACH" attack), but all versions are valid for the session.
- Send it as header `X-CSRF-TOKEN` or as form field `_csrf` (that's the hidden field in the login page).

**Why 401 and not 403?** Debug log (`logging.level.org.springframework.security=DEBUG`):

```
Securing POST /students
Invalid CSRF token found for http://localhost:8096/students
Securing POST /error
Set SecurityContextHolder to anonymous SecurityContext
```

`CsrfFilter` runs **before** `BasicAuthenticationFilter`, so it rejects the request (403) before your password was even checked. Spring then forwards to `/error`, which is itself secured, and the user there is anonymous → **401**. Confusing: if you get 401 on a POST with a correct password, suspect CSRF. Permitting `/error` (`requestMatchers("/error").permitAll()`) shows the real status.

**When to disable CSRF:** CSRF attacks work because the browser sends **cookies automatically**. A **stateless API** authenticated by a header (Basic, JWT bearer token) that isn't sent automatically doesn't need it. That's what the lecturer does next. Keep it on for session/cookie-based browser apps.

---

## 7. Your own `SecurityFilterChain` (Part32)

```java
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        return http.csrf(customizer -> customizer.disable()).
                authorizeHttpRequests(request -> request.anyRequest().authenticated()).
                httpBasic(Customizer.withDefaults()).
                sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)).build();
    }
}
```

As soon as you define a `SecurityFilterChain` bean, Spring Boot's default one is **gone**: you get only what you configure.

| Line | Meaning |
|---|---|
| `@EnableWebSecurity` | Turns on web security config (Boot already does; harmless and common) |
| `HttpSecurity http` | Builder for the filter chain, injected by Spring |
| `csrf(c -> c.disable())` | Remove `CsrfFilter` |
| `authorizeHttpRequests(r -> r.anyRequest().authenticated())` | Every URL needs a logged-in user |
| `httpBasic(Customizer.withDefaults())` | Enable Basic auth with default settings |
| *(no `formLogin(...)`)* | No login page, no `/login` (now `404`) |
| `sessionManagement(... STATELESS)` | Spring Security won't create or use an `HttpSession`: credentials needed on every request |
| `.build()` | Produce the `SecurityFilterChain` |

Filter list now (compare with section 2):

```
DisableEncodeUrlFilter, WebAsyncManagerIntegrationFilter, SecurityContextHolderFilter, HeaderWriterFilter, CorsFilter,
LogoutFilter, BasicAuthenticationFilter, RequestCacheAwareFilter, SecurityContextHolderAwareRequestFilter,
AnonymousAuthenticationFilter, SessionManagementFilter, ExceptionTranslationFilter, AuthorizationFilter
```

`CsrfFilter`, `UsernamePasswordAuthenticationFilter` and the login/logout page filters are gone.

Real results:

| Request | Result |
|---|---|
| `POST /students` without a CSRF token | `200 {"id":3,"name":"Harsh","marks":70}` |
| Browser-like `GET /` without login | `401` + `WWW-Authenticate: Basic` (the browser shows its own login popup), no redirect |
| `GET /login` | `404` |
| `GET /` twice | two different session ids, but a `Set-Cookie: JSESSIONID` still appears |

That last point: `STATELESS` stops **Spring Security** from using sessions, but the lecturer's controller calls `request.getSession()` itself, which creates one. The app code decides that, not the security config.

Want the login form back too: add `.formLogin(Customizer.withDefaults())`, but form login needs a session, so remove `STATELESS`.

### From anonymous class to lambda

Each `http.xxx(...)` takes a **`Customizer<T>`**, a functional interface with one method `void customize(T t)`. The lecturer's course repo (`12.15 Without Lambda`) shows the long form:

```java
// 1. Anonymous classes
Customizer<CsrfConfigurer<HttpSecurity>> custCsrf = new Customizer<CsrfConfigurer<HttpSecurity>>() {
    @Override
    public void customize(CsrfConfigurer<HttpSecurity> configurer) {
        configurer.disable();
    }
};

Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> custHttp =
        new Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry>() {
    @Override
    public void customize(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry registry) {
        registry.anyRequest().authenticated();
    }
};

http.csrf(custCsrf);
http.authorizeHttpRequests(custHttp);
```

```java
// 2. Lambdas, one statement each
http.csrf(customizer -> customizer.disable());
http.authorizeHttpRequests(request -> request.anyRequest().authenticated());
http.httpBasic(Customizer.withDefaults());
return http.build();
```

```java
// 3. Method reference + chaining (each call returns http)
return http.csrf(AbstractHttpConfigurer::disable)
           .authorizeHttpRequests(r -> r.anyRequest().authenticated())
           .httpBasic(Customizer.withDefaults())
           .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
           .build();
```

`Customizer.withDefaults()` is a customizer that does nothing (`t -> {}`), i.e. "enable with defaults".

History: Spring Security 5 used `class SecurityConfig extends WebSecurityConfigurerAdapter` with `configure(HttpSecurity)` and `.and()` chains. That was deprecated in 5.7 and **removed in 6.0**. Old tutorials using it won't compile on Boot 3+. The lambda style is the only one in Security 7.

---

## 8. Several users in memory (Part33, commented code)

```java
@Bean
public UserDetailsService userDetailsService() {

    UserDetails user1 = User
            .withDefaultPasswordEncoder()
            .username("kiran")
            .password("k@123")
            .roles("USER")
            .build();

    UserDetails user2 = User
            .withDefaultPasswordEncoder()
            .username("harsh")
            .password("h@123")
            .roles("ADMIN")
            .build();
    return new InMemoryUserDetailsManager(user1, user2);
}
```

- **`UserDetailsService`** (since Spring Security 2.0): one method, `UserDetails loadUserByUsername(String username)`. Defining this bean replaces the properties user.
- `InMemoryUserDetailsManager` keeps users in a map.
- `User.withDefaultPasswordEncoder()` is **deprecated** (it hashes at startup and the plain password sits in your code). The course version uses a `PasswordEncoder` bean instead:

```java
@Bean
public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

@Bean
public UserDetailsService userDetailsService() {
    UserDetails user = User.withUsername("navin").password(passwordEncoder().encode("n@123")).roles("USER").build();
    UserDetails admin = User.withUsername("admin").password(passwordEncoder().encode("admin@789")).roles("ADMIN").build();
    return new InMemoryUserDetailsManager(user, admin);
}
```

The demo in section 12 uses this style.

---

## 9. Users from the database (Part33)

The pieces:

```
Users (@Entity: id, username, password)      ← your table
UserRepo (JpaRepository) findByUsername       ← Spring Data JPA
MyUserDetailsService implements UserDetailsService
        loadUserByUsername → repo → wrap in UserPrincipal
UserPrincipal implements UserDetails          ← adapter: your Users → what Spring Security understands
DaoAuthenticationProvider                     ← uses the service + a PasswordEncoder
```

Extra dependencies: `spring-boot-starter-data-jpa`, `postgresql`.

```properties
#spring.security.user.name=navin
#spring.security.user.password=telusko

spring.datasource.url=jdbc:postgresql://localhost:5432/telusko1
spring.datasource.username=postgres
spring.datasource.password=12345
```

```java
@Entity
public class Users {
    @Id
    private int id;
    private String username;
    private String password;
    // getters, setters, toString
}
```

(Named `Users`, because `user` is a reserved word in PostgreSQL.)

```java
@Repository
public interface UserRepo extends JpaRepository<Users, Integer> {
    Users findByUsername(String username);
}
```

```java
@Service
public class MyUserDetailsService implements UserDetailsService {

    @Autowired
    private UserRepo userRepo;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Users user = userRepo.findByUsername(username);
        if (user == null) {
            System.out.println("User Not Found");
            throw new UsernameNotFoundException("user not found");
        }
        return new UserPrincipal(user);
    }
}
```

```java
public class UserPrincipal implements UserDetails {

    private Users user;

    public UserPrincipal(Users user) { this.user = user; }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return Collections.singleton(new SimpleGrantedAuthority("USER"));
    }
    @Override public String getPassword() { return user.getPassword(); }
    @Override public String getUsername() { return user.getUsername(); }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public boolean isEnabled() { return true; }
}
```

`UserDetails` methods: username, password (stored/hashed), authorities, and four status flags. Returning `false` from e.g. `isAccountNonLocked()` blocks login (demo: a locked in-memory user got `401`).

```java
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Autowired
    private UserDetailsService userDetailsService;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception { ... same as Part32 ... }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setPasswordEncoder(NoOpPasswordEncoder.getInstance());   // plain text (for now)
        provider.setUserDetailsService(userDetailsService);
        return provider;
    }
}
```

`NoOpPasswordEncoder` compares plain text (deprecated, for demos only).

**The table must exist**: the properties have no `spring.jpa.hibernate.ddl-auto`, and for PostgreSQL the default is `none` (see [15_spring_data_jpa.md](15_spring_data_jpa.md), section 4). Before creating it:

```
basic navin/n@123  →  401
ERROR: relation "users" does not exist
```

The login fails with 401, and the real cause only shows in the log. The lecturer creates the table by hand (pgAdmin):

```sql
create table users (id int primary key, username varchar(50), password varchar(100));
insert into users values (1, 'navin', 'n@123'), (2, 'kiran', 'k@123');
```

Real results:

| Request | Result |
|---|---|
| `navin / n@123` → `GET /` | `200 Welcome to Telusko …` |
| `kiran / k@123` → `GET /students` | `200` list |
| `navin / wrong` | `401` |
| `ghost / x` | `401`, console prints `User Not Found` |
| `navin / telusko` (old properties user) | `401` (commented out; the DB is the only source now) |

Both wrong-password and unknown-user give the same `401` "Bad credentials" on purpose, so attackers can't discover which usernames exist.

---

## 10. Hashing passwords with BCrypt (Part34)

Storing plain passwords means one database leak exposes every user (and their other accounts, since people reuse passwords).

| | Encryption | Hashing |
|---|---|---|
| Reversible? | yes, with the key | **no**, one-way |
| For passwords? | no | **yes** |
| Check a login | – | hash the typed password, compare |

Fast hashes (MD5, SHA-256) are bad for passwords: attackers try billions per second. **BCrypt** is slow on purpose and **salted**:

- **Salt**: random bytes mixed in, so the same password hashes differently every time (no precomputed tables, and equal passwords don't look equal).
- **Cost / strength**: work = 2^strength rounds. Strength 12 = 4× slower than 10.

Real run with `spring-security-crypto` 6.3.1:

```
hash1 $2a$12$FQGLBkOnR4qKb/s35ICjC.ubsHiBuxUELkfskogluDfkwgofpiVcS
hash2 $2a$12$VrEsU6GM/P5XSQIWR40aF.HsuR1HbEM9FaXijYTx6In5TT70CCDxu
same? false  matches1 true  matches2 true  wrong false
strength  4:    3.7 ms per hash
strength 10:  143.7 ms per hash        ← BCryptPasswordEncoder() default
strength 12:  571.3 ms per hash        ← the lecturer's choice
strength 14: 2317.7 ms per hash
```

Same password, two different hashes, and both match. Reading a hash:

```
$2a$12$FQGLBkOnR4qKb/s35ICjC.ubsHiBuxUELkfskogluDfkwgofpiVcS
 │   │  └──────────┬─────────┘└──────────────┬───────────────┘
 │   │        22 chars salt           31 chars hash
 │   └─ cost 12
 └─ algorithm version (2a)
```

The salt and cost are stored **inside** the hash, so `matches()` needs nothing else. Choose a strength that takes ~0.1–1 s on your server: every login pays it (Part34 logins took about 0.66 s).

### Using it (Part34)

```java
@Bean
public AuthenticationProvider authenticationProvider() {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
    provider.setPasswordEncoder(new BCryptPasswordEncoder(12));
    provider.setUserDetailsService(userDetailsService);
    return provider;
}
```

```java
@Service
public class UserService {

    @Autowired
    private UserRepo repo;

    private BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);

    public Users register(Users user) {
        user.setPassword(encoder.encode(user.getPassword()));
        repo.save(user);
        return user;
    }
}
```

```java
@RestController
public class UserController {

    @Autowired
    private UserService service;

    @PostMapping("/register")
    public Users register(@RequestBody Users user) {
        return service.register(user);
    }
}
```

Real results (continuing with the Part33 table):

| Step | Result |
|---|---|
| `navin / n@123` (still **plain text** in the DB) | `401` + log `WARN … BCryptPasswordEncoder : Encoded password does not look like BCrypt` |
| `POST /register` **without logging in** | `401`: `/register` is covered by `anyRequest().authenticated()` |
| Replaced navin's password with a BCrypt hash in the DB, then `navin / n@123` | `200` (0.66 s) |
| As navin: `POST /register {"id":3,"username":"harsh","password":"h@123"}` | `200 {"id":3,"username":"harsh","password":"$2a$12$ZTJv…"}` |
| `harsh / h@123` | `200` |
| Register `asha` **without an id** | `200`, saved with `id 0` |
| Register `ravi` without an id | **`500`**: `duplicate key value violates unique constraint "users_pkey"` |
| Register a second `kiran` (id 9) | `200`, two rows named kiran |
| `kiran / other` | **`401`**: debug log `InternalAuthenticationServiceException: Query did not return a unique result: 2 results were returned` |

Table afterwards:

```
 id | username |        password_start
----+----------+-------------------------------
  0 | asha     | $2a$12$zQw4Qicd0eFhGDumWKvbku
  1 | navin    | $2a$12$FQGLBkOnR4qKb/s35ICjC.
  2 | kiran    | k@123                           ← plain text from Part33: can't log in any more
  3 | harsh    | $2a$12$ZTJviPqFjk0DmdbSiU6yru
  9 | kiran    | $2a$12$gZVqZBLyAALiZWXlJr1JBO
```

What the tests reveal:

1. **Register needs a login**, so the very first user must be inserted by hand with a BCrypt hash. Real apps permit it: `.requestMatchers("/register").permitAll()`.
2. **Old plain-text passwords stop working** after switching encoders. Migrate them, or use `DelegatingPasswordEncoder` (below).
3. **`id` has no `@GeneratedValue`**: without an id every user gets `0`, and the second one fails with a duplicate key (500). Add `@GeneratedValue(strategy = GenerationType.IDENTITY)`.
4. **Usernames aren't unique**: a duplicate breaks login for both. Add a unique constraint (`@Column(unique = true)`) and check before saving.
5. The response **returns the password hash**. Return a DTO without it.
6. Two separate `new BCryptPasswordEncoder(12)` objects (provider and service) must stay in sync. Better: one `@Bean PasswordEncoder` injected into both.

**`DelegatingPasswordEncoder`** stores the algorithm id with the hash, so several formats can coexist and you can upgrade later:

```java
PasswordEncoder enc = PasswordEncoderFactories.createDelegatingPasswordEncoder();
enc.encode("n@123");   // {bcrypt}$2a$10$c1b5OssQ4GXoopprcbG.J.wz2jKSnc5uRbndL1DU/oNMrpNVAd2t6   (real run)
// stored values like "{noop}k@123" or "{bcrypt}$2a$..." are all accepted
```

Spring Boot uses this encoder by default when you don't define one.

---

## 11. Spring Boot 4 / Spring Security 7: the provider code changed

The lecturer's provider was compiled against Boot 4.2.1 (Spring Security **7.2.1**):

```
[ERROR] App.java:[61,46] constructor DaoAuthenticationProvider in class ...DaoAuthenticationProvider cannot be applied to given types;
[ERROR] App.java:[62,17] cannot find symbol      ← setUserDetailsService
```

The no-argument constructor and `setUserDetailsService` were removed. The new form (compiled and run on 4.2.1):

```java
@Bean
public AuthenticationProvider authenticationProvider(UserDetailsService uds, PasswordEncoder encoder) {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider(uds);
    provider.setPasswordEncoder(encoder);
    return provider;
}
```

Simplest of all (works on both): don't declare a provider. If there is exactly one `UserDetailsService` bean and one `PasswordEncoder` bean, Spring Security builds the `DaoAuthenticationProvider` for you.

Also new in Security 7 (real output): the authorities of a password login include a factor marker for multi-factor authentication:

```
hello kiran [ROLE_USER, FactorGrantedAuthority [authority=FACTOR_PASSWORD, issuedAt=2026-12-18T12:41:27.079303100Z]]
```

---

## 12. Authorization: roles and URL rules (extra demo)

The lecturer's config only says "authenticated". Real apps decide **who may do what**:

```java
@Bean
SecurityFilterChain chain(HttpSecurity http) throws Exception {
    return http
        .csrf(c -> c.disable())
        .authorizeHttpRequests(r -> r
            .requestMatchers("/error").permitAll()
            .requestMatchers("/public").permitAll()
            .requestMatchers("/admin/**").hasRole("ADMIN")
            .requestMatchers(HttpMethod.DELETE, "/items/**").hasAnyRole("ADMIN")
            .anyRequest().authenticated())
        .httpBasic(Customizer.withDefaults())
        .build();
}

@Bean
UserDetailsService users(PasswordEncoder enc) {
    UserDetails kiran  = User.withUsername("kiran").password(enc.encode("k@123")).roles("USER").build();
    UserDetails harsh  = User.withUsername("harsh").password(enc.encode("h@123")).roles("ADMIN", "USER").build();
    UserDetails locked = User.withUsername("lock").password(enc.encode("l@123")).roles("USER").accountLocked(true).build();
    return new InMemoryUserDetailsManager(kiran, harsh, locked);
}
```

- Rules are checked **top to bottom, first match wins**: put specific rules first and `anyRequest()` last.
- Matchers: `"/admin/**"` (any depth), `"/items/*"` (one segment), with an `HttpMethod`.
- Rules: `permitAll()`, `denyAll()`, `authenticated()`, `hasRole("ADMIN")`, `hasAnyRole(...)`, `hasAuthority("ROLE_ADMIN")`, `hasAnyAuthority(...)`.
- **Role vs authority**: `roles("ADMIN")` stores the authority `ROLE_ADMIN`, and `hasRole("ADMIN")` checks `ROLE_ADMIN`. `hasAuthority` uses the exact string. The lecturer's `UserPrincipal` returns `new SimpleGrantedAuthority("USER")` (no prefix), so `hasRole("USER")` would **not** match it; use `"ROLE_USER"` there or `hasAuthority("USER")`.

Real results:

| Request | User | Result |
|---|---|---|
| `GET /public` | none | `200 public page` |
| `GET /hello` | none | `401` |
| `GET /hello` | kiran | `200 hello kiran [ROLE_USER]` |
| `GET /admin/stats` | kiran (USER) | **`403 Forbidden`** |
| `GET /admin/stats` | harsh (ADMIN) | `200 admin stats` |
| `DELETE /items/5` | kiran | `403` |
| `DELETE /items/5` | harsh | `200 deleted 5` |
| `GET /hello` | lock (locked account) | `401` |
| `GET /hello` | kiran, wrong password | `401` |

**401 vs 403**: 401 = we don't know who you are (log in); 403 = we know who you are, and you're not allowed. (With `/error` not permitted, the role denials above stayed `403`. The CSRF case in section 6 became `401` because there the user wasn't authenticated yet when the request was rejected.)

---

## 13. Method security: `@PreAuthorize`

Rules on service/controller methods instead of URLs:

```java
@SpringBootApplication
@EnableMethodSecurity                       // turns on @PreAuthorize/@PostAuthorize (Spring Security 5.6+)
public class App { ... }

@PreAuthorize("hasRole('ADMIN')")
@GetMapping("/reports")
String reports() { return "reports (method security)"; }

@PreAuthorize("#name == authentication.name")     // SpEL: compare a parameter with the logged-in user
@GetMapping("/profile/{name}")
String profile(@PathVariable String name) { return "profile of " + name; }
```

| Request | Result |
|---|---|
| `/reports` as kiran | `403` |
| `/reports` as harsh | `200 reports (method security)` |
| `/profile/kiran` as kiran | `200 profile of kiran` |
| `/profile/harsh` as kiran | `403` |

Works through a proxy, like `@Transactional`: calling the method from inside the same class skips the check. Also: `@PostAuthorize` (check the returned value), `@Secured("ROLE_ADMIN")`, `@RolesAllowed`.

---

## 14. Who is logged in?

```java
@GetMapping("/hello")
String hello(Authentication auth) {                        // injected by Spring MVC
    return "hello " + auth.getName() + " " + auth.getAuthorities();
}

@GetMapping("/me")
Map<String, Object> me(@AuthenticationPrincipal UserDetails user) {
    Authentication a = SecurityContextHolder.getContext().getAuthentication();   // works anywhere (services too)
    return Map.of("principal", user.getUsername(), "authorities", user.getAuthorities().toString(),
                  "authType", a.getClass().getSimpleName(), "credentialsAfterLogin", String.valueOf(a.getCredentials()));
}
```

```json
{"authorities":"[ROLE_USER]","principal":"kiran","credentialsAfterLogin":"null","authType":"UsernamePasswordAuthenticationToken"}
```

The password is **erased** from the `Authentication` after login. `SecurityContextHolder` is thread-bound (a `ThreadLocal`): one request, one thread, one user. Also usable: `java.security.Principal principal` as a parameter.

---

## 15. Security headers you get for free

`HeaderWriterFilter` adds these to every response (real output from `/public`):

```
X-Content-Type-Options: nosniff                       ← browser must not guess content types
X-XSS-Protection: 0                                   ← disables the old buggy browser XSS filter (modern advice)
Cache-Control: no-cache, no-store, max-age=0, must-revalidate
Pragma: no-cache
Expires: 0                                            ← don't cache private pages
X-Frame-Options: DENY                                 ← page can't be shown in an <iframe> (clickjacking)
```

Over HTTPS it also sends `Strict-Transport-Security`. That's why the H2 console (which uses frames) breaks once Spring Security is added, unless you allow `headers(h -> h.frameOptions(f -> f.sameOrigin()))`.

---

## 16. Testing secured APIs

```bash
# Linux / macOS / Git Bash
curl -u navin:telusko http://localhost:8080/students
curl -u navin:telusko -H "Content-Type: application/json" -d '{"id":3,"name":"Harsh","marks":70}' http://localhost:8080/students
```
```bat
:: Command Prompt (escape inner quotes)
curl -u navin:telusko http://localhost:8080/students
curl -u navin:telusko -H "Content-Type: application/json" -d "{\"id\":3,\"name\":\"Harsh\",\"marks\":70}" http://localhost:8080/students
```
```powershell
# PowerShell (use curl.exe)
curl.exe -u navin:telusko http://localhost:8080/students
curl.exe -u navin:telusko -H "Content-Type: application/json" -d '{\"id\":3,\"name\":\"Harsh\",\"marks\":70}' http://localhost:8080/students
```

(Windows PowerShell 5.1 strips inner double quotes when calling `curl.exe`, hence `\"`; PowerShell 7.3+ doesn't need them.)

With CSRF on (Part31), keep the session:

```bash
TOKEN=$(curl -s -u navin:telusko -c cj.txt http://localhost:8080/csrf-token | sed 's/.*"token":"\([^"]*\)".*/\1/')
curl -u navin:telusko -b cj.txt -H "X-CSRF-TOKEN: $TOKEN" -H "Content-Type: application/json" \
     -d '{"id":3,"name":"Harsh","marks":70}' http://localhost:8080/students
```

**Postman**: Authorization tab → *Basic Auth* → username/password. For CSRF: GET `/csrf-token`, copy `token`, add header `X-CSRF-TOKEN` to the POST (Postman keeps the `JSESSIONID` cookie automatically).

See what Spring Security decides: `logging.level.org.springframework.security=DEBUG`.

---

## 17. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| Every URL returns 401 / redirects to `/login` after adding the starter | Default: everything secured | Log in, or configure `permitAll()` rules |
| `401` on POST/PUT/DELETE with the **correct** password | CSRF token missing (shown as 401 via `/error`) | Send `X-CSRF-TOKEN` + session cookie, or disable CSRF for a stateless API |
| `403` for a logged-in user | Missing role / `@PreAuthorize` false | Give the role; check `ROLE_` prefix vs `hasAuthority` |
| `hasRole("USER")` never matches DB users | `UserPrincipal` returns authority `"USER"` without `ROLE_` | `new SimpleGrantedAuthority("ROLE_USER")` or `hasAuthority("USER")` |
| `/login` 404 | Custom chain without `formLogin` | Add `.formLogin(Customizer.withDefaults())` (and don't use STATELESS) |
| Generated password gone | You defined users (properties / `UserDetailsService`) | Expected |
| `401` and `relation "users" does not exist` in the log | Users table missing (`ddl-auto` none) | Create the table or set `ddl-auto=update` |
| `Encoded password does not look like BCrypt` | Plain password in DB with BCrypt encoder | Store BCrypt hashes / use `DelegatingPasswordEncoder` |
| `There is no PasswordEncoder mapped for the id "null"` | Default delegating encoder, password stored without `{id}` prefix | Prefix `{noop}`/`{bcrypt}` or define a `PasswordEncoder` bean |
| Can't call `/register` | Endpoint behind `authenticated()` | `.requestMatchers("/register").permitAll()` |
| `500 duplicate key … users_pkey` on register | `int id` without `@GeneratedValue` → id 0 each time | `@GeneratedValue(strategy = IDENTITY)` |
| `401` + `Query did not return a unique result` (debug log) | Duplicate usernames | Unique constraint on `username` |
| `constructor DaoAuthenticationProvider ... cannot be applied` | Spring Security 7 (Boot 4) | `new DaoAuthenticationProvider(userDetailsService)` or no provider bean |
| `WebSecurityConfigurerAdapter` not found | Removed in Security 6 | `SecurityFilterChain` bean |
| H2 console blank after adding security | `X-Frame-Options: DENY` + CSRF | Permit `/h2-console/**`, `frameOptions().sameOrigin()`, ignore CSRF for it |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Authentication vs authorization | Who are you (401) vs what may you do (403) |
| How | Servlet filters before `DispatcherServlet`: `DelegatingFilterProxy` → `FilterChainProxy` → `SecurityFilterChain` |
| Default (starter only) | All URLs secured; user `user` + generated password; form login, Basic, logout, CSRF, headers |
| Form login vs Basic | Session cookie after POST `/login` vs `Authorization: Basic` header each request (Base64, not encryption) |
| Properties user | `spring.security.user.name/password` |
| Session | `JSESSIONID`; id changes at login (session fixation protection) |
| CSRF | Token required on POST/PUT/PATCH/DELETE; `X-CSRF-TOKEN` header or `_csrf` field, same session; disable for stateless header-auth APIs |
| CSRF failure | Shows as 401 (rejected before auth, then `/error` is secured) |
| `SecurityFilterChain` bean | Replaces Boot's default; `csrf`, `authorizeHttpRequests`, `httpBasic`, `formLogin`, `sessionManagement` |
| `Customizer` | Functional interface; anonymous class → lambda → `AbstractHttpConfigurer::disable`; `withDefaults()` |
| STATELESS | Security doesn't use sessions; your own `getSession()` still creates one |
| `UserDetailsService` | `loadUserByUsername` → `UserDetails` (in-memory or DB via `UserPrincipal`) |
| `DaoAuthenticationProvider` | Service + `PasswordEncoder`; Security 7: `new DaoAuthenticationProvider(uds)` |
| BCrypt | Salted, slow hash; `$2a$12$salt+hash`; strength 10 ≈ 0.14 s, 12 ≈ 0.57 s here |
| `DelegatingPasswordEncoder` | `{bcrypt}…`, `{noop}…`: mixed formats, upgradeable |
| Part34 gaps | `/register` needs login; id 0 duplicates; duplicate usernames break login; hash returned |
| URL rules | `requestMatchers(...).permitAll()/hasRole()/authenticated()`, first match wins |
| Roles | `roles("ADMIN")` = authority `ROLE_ADMIN`; `hasRole` adds the prefix |
| Method security | `@EnableMethodSecurity` + `@PreAuthorize("hasRole('ADMIN')")` |
| Current user | `Authentication` param, `@AuthenticationPrincipal`, `SecurityContextHolder` |
| Headers | nosniff, no-cache, `X-Frame-Options: DENY` by default |

---

## Check Yourself

1. What's the difference between authentication and authorization, and which HTTP status goes with each?
<details><summary>Answer</summary>Authentication = proving who you are (fails with 401 Unauthorized). Authorization = whether that identity may do this action (fails with 403 Forbidden). In the demo, kiran without login → 401; kiran logged in calling `/admin/stats` → 403.</details>

2. Where does Spring Security run relative to your controller, and why does that matter?
<details><summary>Answer</summary>As servlet filters (`DelegatingFilterProxy` → `FilterChainProxy` → `SecurityFilterChain`) before the `DispatcherServlet`. A rejected request never reaches your controller code.</details>

3. What do you get just by adding `spring-boot-starter-security`?
<details><summary>Answer</summary>All URLs require login; a user `user` with a generated password printed in the log; a login form at `/login`, a logout page, HTTP Basic, CSRF protection, session fixation protection and security headers.</details>

4. Why did curl get 401 but a browser-like request got 302 to `/login` for the same URL?
<details><summary>Answer</summary>Spring Security picks the entry point by request type: a request accepting `text/html` is redirected to the login page; other clients get 401 with `WWW-Authenticate: Basic`.</details>

5. Form login vs HTTP Basic: how does each send credentials, and is Basic secure?
<details><summary>Answer</summary>Form login: POST `/login` once, then a `JSESSIONID` cookie identifies the session. Basic: an `Authorization: Basic base64(user:pass)` header on every request. Base64 is encoding, not encryption, so Basic must be used over HTTPS.</details>

6. Why did the session id change at login in Part30?
<details><summary>Answer</summary>Session fixation protection: Spring Security creates a new session id on successful login, so an attacker who knew the pre-login id can't hijack the logged-in session.</details>

7. Describe a CSRF attack and how the token prevents it.
<details><summary>Answer</summary>A malicious site makes the victim's browser send a state-changing request to a site where they're logged in; the browser attaches the session cookie automatically. The server requires a secret per-session token in a header or form field; the attacker's page can't read it, so the forged request is rejected.</details>

8. In Part31, how did you make `POST /students` succeed with CSRF enabled?
<details><summary>Answer</summary>Call `GET /csrf-token` (returns `token`, `headerName` `X-CSRF-TOKEN`) while keeping the session cookie, then send the POST with header `X-CSRF-TOKEN: <token>` and the same `JSESSIONID`. Without the cookie or with a wrong token it failed.</details>

9. The POST without a token returned 401 even with the right password. Why not 403?
<details><summary>Answer</summary>`CsrfFilter` runs before `BasicAuthenticationFilter`, so the request is rejected before the user is authenticated. Spring forwards to `/error`, which is secured, and the request there is anonymous, so it ends as 401. The debug log shows `Invalid CSRF token found`.</details>

10. When is it reasonable to disable CSRF?
<details><summary>Answer</summary>For stateless APIs authenticated by a header the browser doesn't send automatically (Basic, JWT bearer). CSRF relies on automatically sent cookies, so keep it for cookie/session-based browser apps.</details>

11. What changes when you declare your own `SecurityFilterChain` bean like Part32's?
<details><summary>Answer</summary>Boot's default chain is replaced. Part32: no CSRF filter (POST works without token), no form login (`/login` 404, browser gets Basic popup), Basic enabled, every request must be authenticated, Spring Security doesn't use sessions (STATELESS).</details>

12. Rewrite `http.csrf(customizer -> customizer.disable())` as an anonymous class and as a method reference.
<details><summary>Answer</summary>Anonymous: `http.csrf(new Customizer<CsrfConfigurer<HttpSecurity>>() { public void customize(CsrfConfigurer<HttpSecurity> c) { c.disable(); } });`. Method reference: `http.csrf(AbstractHttpConfigurer::disable)`.</details>

13. With `STATELESS`, why did a `JSESSIONID` cookie still appear?
<details><summary>Answer</summary>STATELESS only stops Spring Security from creating/using a session. The lecturer's controller calls `request.getSession()`, which creates one.</details>

14. What does `UserDetailsService` do, and what is `UserPrincipal` for?
<details><summary>Answer</summary>`loadUserByUsername(username)` returns a `UserDetails` (username, stored password, authorities, status flags) or throws `UsernameNotFoundException`. `UserPrincipal` adapts the app's `Users` entity to the `UserDetails` interface Spring Security understands.</details>

15. What does `DaoAuthenticationProvider` need, and how do you create it on Spring Boot 4 / Security 7?
<details><summary>Answer</summary>A `UserDetailsService` to load the user and a `PasswordEncoder` to compare passwords. Security 7: `new DaoAuthenticationProvider(userDetailsService)` then `setPasswordEncoder(...)`; the no-arg constructor and `setUserDetailsService` are gone. Or declare no provider and let Spring build it from the two beans.</details>

16. Part33 login failed with 401 before the table existed. Where was the real cause?
<details><summary>Answer</summary>In the server log: `ERROR: relation "users" does not exist`. There's no `ddl-auto`, and PostgreSQL's default is `none`, so the table must be created manually.</details>

17. Why hash passwords instead of encrypting them, and why BCrypt rather than SHA-256?
<details><summary>Answer</summary>Hashing is one-way: a leak doesn't reveal passwords, and login just compares hashes. SHA-256 is fast (billions of guesses per second); BCrypt is deliberately slow (tunable cost) and salted, so brute force and precomputed tables are impractical.</details>

18. Encoding `n@123` twice gave different hashes. How can `matches` still work? Explain `$2a$12$...`.
<details><summary>Answer</summary>Each hash includes its own random salt. `$2a` = version, `12` = cost (2^12 rounds), then 22 chars of salt and 31 chars of hash. `matches` reads the salt and cost from the stored hash, hashes the typed password the same way and compares.</details>

19. After switching to BCrypt, why could `navin/n@123` not log in, and what did the log say?
<details><summary>Answer</summary>The DB still held the plain text `n@123`, which isn't a BCrypt hash: `Encoded password does not look like BCrypt` → 401. Migrate passwords, or use `DelegatingPasswordEncoder` with `{noop}`/`{bcrypt}` prefixes.</details>

20. List four problems the tests found in Part34's registration.
<details><summary>Answer</summary>(1) `/register` requires login (401), so the first user must be added by hand. (2) No `@GeneratedValue`: users without an id get 0, and the second fails with a duplicate key (500). (3) Duplicate usernames are allowed, and then `findByUsername` fails ("2 results") so neither can log in. (4) The response returns the password hash.</details>

21. `roles("ADMIN")` vs `hasRole` vs `hasAuthority`: how do they relate? Why wouldn't `hasRole("USER")` work with the lecturer's `UserPrincipal`?
<details><summary>Answer</summary>`roles("ADMIN")` stores authority `ROLE_ADMIN`; `hasRole("ADMIN")` checks `ROLE_ADMIN`; `hasAuthority` checks the exact string. `UserPrincipal` returns authority `"USER"` (no `ROLE_` prefix), so only `hasAuthority("USER")` matches.</details>

22. Write URL rules: `/public` open, `/admin/**` only for ADMIN, DELETE on `/items/**` only for ADMIN, everything else needs login.
<details><summary>Answer</summary>`r.requestMatchers("/public").permitAll().requestMatchers("/admin/**").hasRole("ADMIN").requestMatchers(HttpMethod.DELETE, "/items/**").hasRole("ADMIN").anyRequest().authenticated()`. Order matters: first match wins, `anyRequest()` last.</details>

23. How do you protect a single method, and what did `@PreAuthorize("#name == authentication.name")` do in the demo?
<details><summary>Answer</summary>`@EnableMethodSecurity` plus `@PreAuthorize(...)` on the method. The SpEL compares the path parameter with the logged-in username: kiran could read `/profile/kiran` (200) but not `/profile/harsh` (403).</details>

24. Name three ways to get the current user in a controller. What happens to the password after login?
<details><summary>Answer</summary>An `Authentication` (or `Principal`) method parameter, `@AuthenticationPrincipal UserDetails user`, and `SecurityContextHolder.getContext().getAuthentication()`. Credentials are erased: `getCredentials()` returned `null`.</details>
