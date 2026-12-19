# Microservices

- **Video:** [starts at 52:08:08](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=187688s)
- **Lecturer's code:** [navinreddy20/MicroserviceTutorials](https://github.com/navinreddy20/MicroserviceTutorials). It has four Spring Boot projects and one SQL file:
  - `service-registry`: Eureka server, port 8761.
  - `question-service`: questions plus PostgreSQL `questiondb`, port 8080 (no `server.port` set).
  - `quiz-service`: quizzes plus PostgreSQL `quizdb`, port 8090. It calls question-service with OpenFeign.
  - `api-gateway`: Spring Cloud Gateway, port 8765.
  - `question-table-data.sql`: 16 sample questions.
  - Versions: Spring Boot 3.1.1/3.1.2, **Spring Cloud 2022.0.3**, Java 17.
- **Tested here with:** JDK 25 and PostgreSQL 18.
  - I ran all four services, plus a **second question-service on port 8081**.
  - I loaded the SQL file and called every endpoint directly and through the gateway.
  - I then killed instances to see what breaks.
  - All outputs below are real unless marked otherwise.
- The database password in the lecturer's `application.properties` is not shown here. Use your own (environment variables, §15).

This part splits the **quiz app** (the monolith built earlier with Spring Boot + JPA + PostgreSQL) into microservices.

---

## 1. Monolith vs microservices

A **monolith** is one deployable application that holds all features. For example, the quiz app is one Spring Boot jar with `QuestionController`, `QuizController`, one database and one process.

A **microservice architecture** splits the application into **small services that are deployed independently**:
- each service owns one business capability;
- each has its own process, its own database, and its own release schedule;
- services talk over the network (HTTP/REST, or messaging such as Kafka, part 27).

| | Monolith | Microservices |
|---|---|---|
| Deploy | one artifact; a small change redeploys everything | each service on its own |
| Scale | whole app (copy the entire jar) | only the busy service (e.g. 5× question-service) |
| Tech choice | one stack | per service (Java here, Python there…) |
| Failure | a memory leak can take down everything | isolated… **if** you build for it (§13–14) |
| Data | one database, joins and transactions are easy | **database per service**; no cross-service joins/transactions |
| Calls | in-memory method call (ns) | network call (ms), can fail, can be slow |
| Complexity | in the code | in the **infrastructure**: discovery, gateway, config, tracing, deployment |
| Team | one team / codebase | a team per service ("you build it, you run it") |

**When a monolith is better:** small teams, new products, and unclear domain boundaries. A well-structured "modular monolith" is often the right first step. Microservices solve **organisational and scaling** problems and cost a lot of operational work.

**C++ analogy:**
- A monolith is like one executable that links every library statically.
- Microservices are like separate processes that talk through IPC/sockets.
- You gain isolation and independent upgrades, but each call is now a remote call that can time out, and you need a way to find the other processes (service discovery).

---

## 2. The lecturer's plan: splitting the quiz app

The monolith had two controllers, `QuestionController` and `QuizController`, sharing one database. The quiz part used `QuestionDao` directly. After the split:

```
                         client (browser / Postman / curl)
                                     │
                                     ▼
                      ┌─────────────────────────────┐
                      │   api-gateway  :8765        │  Spring Cloud Gateway (Netty)
                      │   /quiz-service/**          │  routes by service name
                      │   /question-service/**      │
                      └──────┬───────────────┬──────┘
                             │ lb://         │ lb://
              ┌──────────────▼───┐      ┌────▼──────────────────────┐
              │ quiz-service     │Feign │ question-service          │
              │ :8090            ├─────►│ :8080   (and :8081 copy)  │
              │ Quiz, quizdb     │  lb  │ Question, questiondb      │
              └───────┬──────────┘      └────────────┬──────────────┘
                      │ register/heartbeat           │ register/heartbeat
                      ▼                              ▼
                 ┌────────────────────────────────────────┐
                 │ service-registry :8761 (Eureka server) │
                 └────────────────────────────────────────┘
       PostgreSQL: quizdb  ◄── quiz-service      question-service ──► questiondb
```

The lecturer's steps, in video order:
1. Create **question-service** by copying the monolith's question code. Add three endpoints the quiz side needs: `generate`, `getQuestions`, `getScore`.
2. Create **quiz-service** with only the quiz code. It no longer has `QuestionDao`, so it must **call question-service over HTTP**.
3. Starting with a hard-coded URL is a bad idea (§6), so add a **service registry** (Eureka) and make both services clients.
4. Use **OpenFeign** in quiz-service: declare an interface and Spring generates the HTTP client.
5. Run a **second instance** of question-service to show **load balancing**.
6. Add an **API gateway** so clients use one entry point.

---

## 3. Project setup (Spring Initializr)

Every project is created at [start.spring.io](https://start.spring.io). The Spring Cloud parts come from the **Spring Cloud BOM** (release train). Initializr adds it when you pick a Cloud dependency:

```xml
<properties>
    <java.version>17</java.version>
    <spring-cloud.version>2022.0.3</spring-cloud.version>
</properties>

<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.springframework.cloud</groupId>
            <artifactId>spring-cloud-dependencies</artifactId>
            <version>${spring-cloud.version}</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

| Project | Initializr dependencies (lecturer's pom) |
|---|---|
| service-registry | **Eureka Server** (`spring-cloud-starter-netflix-eureka-server`) |
| question-service | Spring Web, Spring Data JPA, PostgreSQL Driver, Lombok, **Eureka Discovery Client** (openfeign is commented out) |
| quiz-service | Spring Web, Spring Data JPA, PostgreSQL Driver, Lombok, **Eureka Discovery Client**, **OpenFeign** |
| api-gateway | **Gateway** (`spring-cloud-starter-gateway`), **Eureka Discovery Client** |

- **Release train names:** they used to be London Tube stations (Hoxton, Ilford…). Since 2020 they are **calendar versions**: `2022.0.x` "Kilburn" pairs with Boot 3.0/3.1, `2023.0.x` with Boot 3.2/3.3, `2024.0.x` with 3.4, `2025.0.x` with 3.5, and `2025.1.x`/`2026.0.x` with Boot 4.
  - Always use the train that matches your Boot version. See the compatibility table at [spring.io/projects/spring-cloud](https://spring.io/projects/spring-cloud).
  - A mismatch fails at startup with a "Spring Boot [x] is not compatible with this Spring Cloud release train" error.
- **Building on JDK 25** (Boot 3.1 with Lombok) needed the same flags as earlier parts, then `BUILD SUCCESS` for all four:
  ```
  mvn package -DskipTests -Dlombok.version=1.18.48 -Dmaven.compiler.proc=full -Dmaven-compiler-plugin.version=3.13.0
  ```
  On JDK 17/21 a plain `mvn package` works.

---

## 4. question-service

`application.properties` (password removed):
```properties
spring.application.name=question-service
spring.datasource.driver-class-name=org.postgresql.Driver
spring.datasource.url=jdbc:postgresql://localhost:5432/questiondb
spring.datasource.username=postgres
spring.datasource.password=<your password>
spring.jpa.hibernate.ddl-auto=update
spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect
```
- `spring.application.name` is **the name under which the service registers** in Eureka. Eureka shows it upper-cased as `QUESTION-SERVICE`. Feign and the gateway use it.
- There is no `server.port`, so the default is 8080.

Entity and DAO (same as the monolith):
```java
@Data @Entity
public class Question {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    private String questionTitle;
    private String option1, option2, option3, option4;   // 4 separate fields in the repo
    private String rightAnswer;
    private String difficultylevel;
    private String category;
}

public interface QuestionDao extends JpaRepository<Question, Integer> {
    List<Question> findByCategory(String category);

    @Query(value = "SELECT q.id FROM question q Where q.category=:category ORDER BY RANDOM() LIMIT :numQ",
           nativeQuery = true)
    List<Integer> findRandomQuestionsByCategory(String category, int numQ);
}
```
- The random query now returns **only ids** (`List<Integer>`), because the quiz service will store ids, not full questions.
- `:category` and `:numQ` bind by name without `@Param`. This works because Spring Boot's parent pom compiles with `-parameters`.

Controller (`@RequestMapping("question")`):

| Method | Path | Purpose |
|---|---|---|
| GET | `/question/allQuestions` | all questions (with answers) |
| GET | `/question/category/{category}` | by category |
| POST | `/question/add` | insert a question |
| **GET** | `/question/generate?categoryName=Java&numQuestions=5` | **new**: random ids for a quiz |
| **POST** | `/question/getQuestions` (body: `[1,2,3]`) | **new**: ids → `QuestionWrapper`s (no answers) |
| **POST** | `/question/getScore` (body: `[{"id":1,"response":"..."}]`) | **new**: count right answers |

```java
@PostMapping("getQuestions")
public ResponseEntity<List<QuestionWrapper>> getQuestionsFromId(@RequestBody List<Integer> questionIds){
    System.out.println(environment.getProperty("local.server.port"));   // which instance served me?
    return questionService.getQuestionsFromId(questionIds);
}
```
`Environment` (autowired) plus `local.server.port` gives the **actual** port the embedded server is listening on. The lecturer prints it to show load balancing in §9.

Real results, calling question-service directly after loading `question-table-data.sql`:
```
GET  /question/allQuestions                 → 16 questions
GET  /question/category/Java                → 9      (/category/JAVA → 1, /category/java → 0)
GET  /question/generate?categoryName=Java&numQuestions=3 → [6,10,4], again → [6,3,8]  (random)
POST /question/getQuestions  [1,2]          → 2 wrappers, no rightAnswer field
POST /question/getScore  [{"id":1,"response":"extends"},{"id":3,"response":"false"},{"id":4,"response":"catch"}] → 2
```
The category match is **case-sensitive**: the SQL file has `'JAVA'` for id 1 and `'Java'` for ids 2–10 (§12).

---

## 5. quiz-service and "database per service"

```properties
spring.application.name=quiz-service
server.port=8090
spring.datasource.url=jdbc:postgresql://localhost:5432/quizdb
# … same driver/username/ddl-auto/dialect lines
```

```java
@Entity @Data
public class Quiz {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    private String title;
    @ElementCollection
    private List<Integer> questionIds;   // ids only – the questions live in ANOTHER database
}
```
In the monolith, `Quiz` had `@ManyToMany List<Question> questions`. Now **quizdb cannot reference questiondb**: there is no foreign key and no join. The quiz stores only the ids. `@ElementCollection` creates a side table.

Real tables after `POST /quiz/create`:
```
quizdb=# \dt  →  quiz, quiz_question_ids
quiz_question_ids for quiz 1  →  4, 3, 5, 8, 9
```

**Database per service** rules:
- Only question-service touches `questiondb`; everyone else goes through its API. That is what makes services independently deployable: you can change a table without breaking others.
- Consequences:
  - **no cross-service transactions**: if `create` saves the quiz and something else fails, you need a saga or compensation, not `@Transactional`;
  - **data duplication**: you copy what you need, or store ids;
  - **eventual consistency**: e.g. if question 5 is deleted, quiz 1 still points to it, and `get/1` then returns 500 (§12).

**DTOs are duplicated.** quiz-service has its own copies of `QuestionWrapper` and `Response`. It cannot import question-service's classes because they are separate projects. Options are copying them (the lecturer's approach), a shared "contracts" library jar, or generating them from an OpenAPI spec.

quiz-service's copy of `QuestionWrapper` has **no no-arg constructor**, only an all-args one. Feign/Jackson still decoded it in the real run. Spring Boot compiles with `-parameters`, and Jackson's parameter-names module can then use that constructor. Adding `@NoArgsConstructor` is still the safer choice.

```java
@RestController @RequestMapping("quiz")
public class QuizController {
    @PostMapping("create")    ResponseEntity<String> createQuiz(@RequestBody QuizDto quizDto)        // {categoryName,numQuestions,title}
    @PostMapping("get/{id}")  ResponseEntity<List<QuestionWrapper>> getQuizQuestions(@PathVariable Integer id)
    @PostMapping("submit/{id}") ResponseEntity<Integer> submitQuiz(@PathVariable Integer id, @RequestBody List<Response> responses)
}
```
- `QuizDto` replaces the monolith's three `@RequestParam`s with a JSON body.
- `get/{id}` is a **POST** in the repo, even though it only reads. It should be `GET` (§12).

---

## 6. Calling another service: why a registry?

quiz-service has to call `http://localhost:8080/question/generate…`. The first idea is to hard-code that URL with `RestTemplate`:
```java
// works, but…
restTemplate.getForObject("http://localhost:8080/question/generate?categoryName=Java&numQuestions=5", …);
```
Problems with that:
- **host and port change** (cloud, containers, a new machine);
- there may be **several instances** (8080, 8081…), and you want to spread the load;
- instances **come and go**: crashes, scaling, redeploys.

**Service discovery** fixes this:
1. Every instance **registers** itself in a **registry** (name → list of host:port) and sends **heartbeats**.
2. Callers **ask the registry by name**. A client-side **load balancer** picks one instance.

The caller only knows the name `QUESTION-SERVICE`.

| Registry options | Notes |
|---|---|
| **Netflix Eureka** (Spring Cloud Netflix) | used in the lecture; a Spring Boot app itself |
| Consul, Zookeeper | Spring Cloud Consul / Zookeeper |
| **Kubernetes** Services/DNS | on K8s you usually don't run Eureka at all |

---

## 7. Eureka server (service-registry)

```java
@SpringBootApplication
@EnableEurekaServer
public class ServiceRegistryApplication { … }
```
```properties
spring.application.name=service-registry
server.port=8761
eureka.instance.hostname=localhost
eureka.client.fetch-registry=false        # I'm the registry: don't fetch from another registry
eureka.client.register-with-eureka=false  # …and don't register myself
```
- 8761 is Eureka's conventional port. Clients default to `http://localhost:8761/eureka/`, which is why the lecturer's clients don't set `eureka.client.service-url.defaultZone`.
- The Eureka server includes a Eureka *client*. The two `false` lines stop a standalone server from trying to talk to peers (otherwise you get "Cannot execute request on any known server" errors in the log).
- In production you run **2+ registry nodes** that replicate (peer awareness), each with `defaultZone` pointing at the others.

Real startup: `Started ServiceRegistryApplication in 4.702 seconds`, `Started Eureka Server`, Tomcat on 8761.

- **Dashboard:** `http://localhost:8761/` lists "Instances currently registered with Eureka", renew stats and self-preservation status.
- **REST:** `GET http://localhost:8761/eureka/apps` (send `Accept: application/json` for JSON, the default is XML).

---

## 8. Eureka clients: registration, heartbeats, caches

Add `spring-cloud-starter-netflix-eureka-client` and set `spring.application.name`. That's all; it registers automatically. (`@EnableDiscoveryClient` is optional and has not been needed since Spring Cloud Edgware, 2017.)

Real log lines (one per service):
```
DiscoveryClient_QUESTION-SERVICE/ANKIT:question-service - registration status: 204
DiscoveryClient_QUESTION-SERVICE/ANKIT:question-service:8081 - registration status: 204
DiscoveryClient_QUIZ-SERVICE/ANKIT:quiz-service:8090 - registration status: 204
DiscoveryClient_API-GATEWAY/ANKIT:api-gateway:8765 - registration status: 204
```
- **Instance id** = `hostname:application-name:server.port`. The 8080 instance shows no port because `server.port` was never *set*; the default 8080 doesn't count. Set `eureka.instance.instance-id=${spring.application.name}:${random.value}` or similar to make ids unique and readable.
- `/eureka/apps` was **empty right after** all four registered. **After ~30 s** it listed API-GATEWAY, QUESTION-SERVICE (2), QUIZ-SERVICE, all `UP`. Lesson: discovery is **eventually consistent**; several caches each add delay:

| Timer (defaults) | Property | Effect |
|---|---|---|
| heartbeat every 30 s | `eureka.instance.lease-renewal-interval-in-seconds` | client → server "I'm alive" |
| expire after 90 s without heartbeat | `eureka.instance.lease-expiration-duration-in-seconds` | server may evict |
| server response cache 30 s | `eureka.server.response-cache-update-interval-ms` | why `/eureka/apps` was empty at first |
| client registry fetch 30 s | `eureka.client.registry-fetch-interval-seconds` | callers see new/removed instances late |
| LoadBalancer cache 35 s | `spring.cloud.loadbalancer.cache.ttl` | another cache on the caller side |
| eviction task every 60 s | `eureka.server.eviction-interval-timer-in-ms` | seen in the log: "Running the evict task" each minute |

A new instance can take **up to about a minute** before callers use it, and a dead one can keep getting traffic for **several minutes** (§13). Graceful shutdown (Ctrl+C / SIGTERM) **deregisters** immediately; a kill doesn't.

---

## 9. OpenFeign: declarative HTTP clients

Instead of writing `RestTemplate` code, you **declare an interface** and Spring Cloud OpenFeign generates the implementation at runtime (a JDK dynamic proxy):

```java
@SpringBootApplication
@EnableFeignClients                       // scan for @FeignClient interfaces
public class QuizServiceApplication { … }

@FeignClient("QUESTION-SERVICE")          // Eureka name, not a URL
public interface QuizInterface {
    @GetMapping("question/generate")
    ResponseEntity<List<Integer>> getQuestionsForQuiz(@RequestParam String categoryName,
                                                      @RequestParam Integer numQuestions);

    @PostMapping("question/getQuestions")
    ResponseEntity<List<QuestionWrapper>> getQuestionsFromId(@RequestBody List<Integer> questionIds);

    @PostMapping("question/getScore")
    ResponseEntity<Integer> getScore(@RequestBody List<Response> responses);
}
```
- The lecturer **copies the method signatures from question-service's controller**. Same annotations, same paths with the class-level `question/` prefix added.
- `@FeignClient("QUESTION-SERVICE")` means: resolve the name via the **DiscoveryClient** (Eureka), pick an instance with **Spring Cloud LoadBalancer**, then send the HTTP request. The name is case-insensitive.
- Use it like any bean:

```java
@Service
public class QuizService {
    @Autowired QuizDao quizDao;
    @Autowired QuizInterface quizInterface;

    public ResponseEntity<String> createQuiz(String category, int numQ, String title) {
        List<Integer> questions = quizInterface.getQuestionsForQuiz(category, numQ).getBody();
        Quiz quiz = new Quiz();
        quiz.setTitle(title);
        quiz.setQuestionIds(questions);
        quizDao.save(quiz);
        return new ResponseEntity<>("Success", HttpStatus.CREATED);
    }
    public ResponseEntity<List<QuestionWrapper>> getQuizQuestions(Integer id) {
        Quiz quiz = quizDao.findById(id).get();
        return quizInterface.getQuestionsFromId(quiz.getQuestionIds());
    }
    public ResponseEntity<Integer> calculateResult(Integer id, List<Response> responses) {
        return quizInterface.getScore(responses);       // note: id is never used (§12)
    }
}
```
The lecturer's path from long form to short form:

| Approach | Code |
|---|---|
| hard-coded `RestTemplate` | `new RestTemplate().getForObject("http://localhost:8080/question/…")` |
| `@LoadBalanced RestTemplate` / `WebClient` | `restTemplate.getForObject("http://QUESTION-SERVICE/question/…")` |
| **OpenFeign** | `quizInterface.getQuestionsForQuiz("Java", 5)`; no URLs or HTTP code at all |
| Spring 6 **HTTP Interface** (`@HttpExchange` + `RestClient`, Boot 3.2+) | same idea as Feign, built into Spring Framework |

Spring Cloud OpenFeign is now **feature-complete** (maintenance mode). The Spring team recommends **Spring Framework HTTP interfaces** for new code. With Boot 4 / Spring Framework 7, `@ImportHttpServices` makes them as easy as Feign. Feign is still widely used.

Feign errors: a non-2xx response throws `FeignException` (e.g. `FeignException$InternalServerError`). A connection failure throws `RetryableException`, but Spring Cloud's default `Retryer` is `NEVER_RETRY`, so nothing is retried unless you configure it.

---

## 10. Load balancing with multiple instances

Start a second question-service on another port (the lecturer does this in IntelliJ via **Edit Configurations → Copy → VM option `-Dserver.port=8081`**):
```
java -jar question-service/target/question-service-0.0.1-SNAPSHOT.jar --server.port=8081
```
Both register under `QUESTION-SERVICE`. Spring Cloud LoadBalancer (which replaced Netflix Ribbon in 2020) picks instances **round-robin** by default.

Real test: create a quiz, then call `get/1` six times:
```
POST /quiz/create {"categoryName":"Java","numQuestions":5,"title":"Java Quiz"} → "Success" 201
POST /quiz/get/1  ×6  → same 5 questions every time
printed local.server.port:   8080 → 3 times,   8081 → 3 times      (round-robin)
POST /quiz/submit/1 [ …answers… ] → 2
```
- This is **client-side load balancing**: the *caller* (quiz-service) holds the instance list and chooses. With a server-side load balancer (nginx, AWS ALB) the client sends to one address and the LB chooses.
- Other strategy: `RandomLoadBalancer`, set with `@LoadBalancerClient(name="QUESTION-SERVICE", configuration=…)`.
- **Both instances share `questiondb`.** Instances of the same service are copies, which is fine. Different services must not share a database.

---

## 11. API Gateway (Spring Cloud Gateway)

Without a gateway the client must know every service's host and port (8080, 8081, 8090…). A **gateway** gives **one entry point**, and is the natural place for:
- routing;
- authentication/JWT checks (parts 18–19);
- rate limiting, CORS, logging;
- request/response rewriting.

```properties
spring.application.name=api-gateway
server.port=8765
spring.cloud.gateway.discovery.locator.enabled=true            # auto-create a route per Eureka service
spring.cloud.gateway.discovery.locator.lower-case-service-id=true
```
No Java code is needed.
- Spring Cloud Gateway is **reactive**: it runs on **Netty**, not Tomcat (`Netty started on port 8765` in the log). That's why it must not include `spring-boot-starter-web`.
- With the discovery locator, each service gets a route `/{service-id}/**` → `lb://SERVICE-ID`, and the prefix is stripped.

Real results:
```
POST http://localhost:8765/quiz-service/quiz/create {"categoryName":"Python","numQuestions":3,"title":"Py"} → 201 "Success"
POST http://localhost:8765/quiz-service/quiz/get/2           → questions [14, 15, 16]
GET  http://localhost:8765/question-service/question/allQuestions → 16 questions
GET  http://localhost:8765/QUESTION-SERVICE/question/allQuestions → 404   (lower-case-service-id=true)
GET  http://localhost:8765/no-such-service/x                 → 404
GET  http://localhost:8765/actuator/gateway/routes           → 404   (no actuator in the project)
```
- `lower-case-service-id=true` means the **lowercase** URL works and the uppercase one returns 404. Without it, only `/QUESTION-SERVICE/...` works.
- To see the generated routes, add `spring-boot-starter-actuator` plus `management.endpoints.web.exposure.include=gateway` (some versions also need `management.endpoint.gateway.enabled=true`).

**Explicit routes** give nicer URLs (`/quiz/**` instead of `/quiz-service/quiz/**`) and full control (Boot 3.1 property names):
```properties
spring.cloud.gateway.routes[0].id=quiz
spring.cloud.gateway.routes[0].uri=lb://QUIZ-SERVICE
spring.cloud.gateway.routes[0].predicates[0]=Path=/quiz/**
spring.cloud.gateway.routes[1].id=question
spring.cloud.gateway.routes[1].uri=lb://QUESTION-SERVICE
spring.cloud.gateway.routes[1].predicates[0]=Path=/question/**
```
or in Java:
```java
@Bean
RouteLocator routes(RouteLocatorBuilder b) {
    return b.routes()
        .route("quiz", r -> r.path("/quiz/**").uri("lb://QUIZ-SERVICE"))
        .route("question", r -> r.path("/question/**")
                                 .filters(f -> f.addRequestHeader("X-From", "gateway"))
                                 .uri("lb://QUESTION-SERVICE"))
        .build();
}
```
Vocabulary:
- **Route**: an id, a target URI, predicates and filters.
- **Predicate**: the match condition (Path, Method, Header, Host, Query…).
- **Filter**: modifies the request or response (AddRequestHeader, StripPrefix, RewritePath, CircuitBreaker, RequestRateLimiter, Retry…).

**Ways in.** Services are still reachable directly (`localhost:8090`). In production only the gateway is exposed, and the services sit in a private network.

---

## 12. Bugs and weak spots found by running the lecturer's code

| # | Finding (real) | Cause | Fix |
|---|---|---|---|
| 1 | `POST /question/add` → **500**, `duplicate key value violates unique constraint … Key (id)=(1) already exists` | SQL file inserts ids 1–16 explicitly; the `SERIAL` sequence stays at 1 | `SELECT setval('question_id_seq', (SELECT MAX(id) FROM question));` → retested: **201**, new id **17** |
| 2 | `/category/JAVA` → 1, `/category/Java` → 9, `java` → 0 | data inconsistency + case-sensitive `=` | clean data; `findByCategoryIgnoreCase`; `lower(category)=lower(:category)` |
| 3 | `POST /question/getQuestions [999]` → **500** | `findById(id).get()` on empty `Optional` | `orElseThrow(() -> new ResponseStatusException(NOT_FOUND))` |
| 4 | `POST /quiz/get/999` → **500** | same `.get()` in quiz-service | return 404 |
| 5 | `POST /quiz/submit/999` → **200, score 1** | `calculateResult` ignores the quiz id | load the quiz, check responses belong to it |
| 6 | `get/{id}` is a POST | read-only endpoint | `@GetMapping("get/{id}")` |
| 7 | services catch `Exception`, print, return 400 with an empty list | hides real errors | `@RestControllerAdvice` (part 17) |
| 8 | Q2 text says "output of the following code snippet" with no snippet | data bug in SQL file | fix the data |
| 9 | 8080 instance id `ANKIT:question-service` (no port) | `server.port` unset | set ports / custom `instance-id` |
| 10 | DB password in `application.properties` committed to Git | — | environment variables / config server / secrets manager |

---

## 13. What happens when an instance dies (real experiment)

With 8080 and 8081 both up, I **killed 8081** (`taskkill /F`, a crash with no deregistration). Then I called `POST localhost:8090/quiz/get/1` repeatedly for **150 s**:
```
ok = 35, fail = 34   — failures roughly every other call, all HTTP 500
quiz.log: feign.RetryableException: Connection refused: getsockopt
Eureka /eureka/apps after 150 s: QUESTION-SERVICE still lists 8081 and 8080
```
Then I killed 8080 too (**no** question instance alive):
```
POST /quiz/get/1                                   → 500 (RetryableException: Connection refused)
GET  :8765/question-service/question/allQuestions  → 500
```
Why the dead instance kept getting traffic:
1. Round-robin doesn't check health. It keeps choosing the cached list, so half the calls go to the dead port.
2. The instance only expires after **90 s** without a heartbeat, and only then if eviction is allowed.
3. The dashboard showed **`Lease expiration enabled: false`, `Renews threshold 8`, `Renews (last min) 6`**. This is Eureka **self-preservation**: when renewals drop below about 85% of the expected rate, Eureka assumes a *network* problem rather than dead instances and **stops evicting**. With only a few instances on a dev machine, one crash is enough to trigger it. The dashboard shows the red "EMERGENCY! EUREKA MAY BE INCORRECTLY CLAIMING INSTANCES ARE UP…" banner in that state.
4. Even after eviction, the caller's own caches (registry fetch 30 s, LoadBalancer 35 s) delay the update.

Dev-only settings to make removal fast (not for production):
```properties
# registry
eureka.server.enable-self-preservation=false
eureka.server.eviction-interval-timer-in-ms=5000
# clients
eureka.instance.lease-renewal-interval-in-seconds=5
eureka.instance.lease-expiration-duration-in-seconds=15
```
**Lesson:** in a distributed system, a remote call **will** sometimes fail, and the registry is never perfectly up to date. Callers must protect themselves (§14).

---

## 14. Resilience: timeouts, retries, circuit breakers

*The lecture doesn't cover this; it is the standard answer to §13. The code below wasn't run here.*

**1. Timeouts.** Never wait forever. Feign settings (prefix `spring.cloud.openfeign` since Spring Cloud 2022.0, formerly `feign.`):
```properties
spring.cloud.openfeign.client.config.default.connect-timeout=2000
spring.cloud.openfeign.client.config.default.read-timeout=5000
# per client: …client.config.QUESTION-SERVICE.read-timeout=3000
```

**2. Retry on another instance.** This would have hidden the dead 8081. Add `spring-retry` and:
```properties
spring.cloud.loadbalancer.retry.enabled=true
spring.cloud.loadbalancer.retry.max-retries-on-same-service-instance=0
spring.cloud.loadbalancer.retry.max-retries-on-next-service-instance=1
spring.cloud.loadbalancer.retry.retry-on-all-operations=true   # our calls are POST; by default only GET is retried
```
Only retry **idempotent** operations. Retrying a non-idempotent POST like `create` could create two quizzes.

LoadBalancer **health-check** instance lists (`spring.cloud.loadbalancer.configurations=health-check`) are another option. They ping instances and drop dead ones.

**3. Circuit breaker** (Resilience4j, via Spring Cloud CircuitBreaker). After N failures the breaker **opens** and calls fail fast without touching the network. After a wait it goes **half-open**, lets a few test calls through, and closes again if they succeed.
```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-circuitbreaker-resilience4j</artifactId>
</dependency>
```
```properties
spring.cloud.openfeign.circuitbreaker.enabled=true
resilience4j.circuitbreaker.instances.default.sliding-window-size=10
resilience4j.circuitbreaker.instances.default.failure-rate-threshold=50
resilience4j.circuitbreaker.instances.default.wait-duration-in-open-state=10s
```
```java
@FeignClient(name = "QUESTION-SERVICE", fallback = QuizInterfaceFallback.class)
public interface QuizInterface { … }

@Component
class QuizInterfaceFallback implements QuizInterface {
    public ResponseEntity<List<Integer>> getQuestionsForQuiz(String c, Integer n) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }
    // … other methods: cached/default answers or 503
}
```
Outside Feign you can use `@CircuitBreaker(name="questions", fallbackMethod="…")` (resilience4j-spring-boot3) or `CircuitBreakerFactory`.

Other patterns: **bulkhead** (limit concurrent calls so one slow dependency can't use up all threads), **rate limiter**, and **time limiter**.

**C++ analogy:** a circuit breaker is like a guard object that counts failures and short-circuits a function pointer to a fallback until a timer expires.

---

## 15. Running the whole system

**Order:** PostgreSQL → registry → question-service (1 or 2) → quiz-service → gateway. Clients started before the registry keep retrying, so order is a convenience, not a requirement.

**1. Databases** (psql):
```sql
CREATE DATABASE questiondb;
CREATE DATABASE quizdb;
\c questiondb
\i question-table-data.sql
SELECT setval('question_id_seq', (SELECT MAX(id) FROM question));   -- §12 #1
```

**2. Override DB settings without editing files** (Spring maps `SPRING_DATASOURCE_URL` to `spring.datasource.url`):

Linux/macOS:
```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/questiondb
export SPRING_DATASOURCE_PASSWORD=yourpass
java -jar question-service/target/question-service-0.0.1-SNAPSHOT.jar
```
Command Prompt:
```bat
set SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/questiondb
set SPRING_DATASOURCE_PASSWORD=yourpass
java -jar question-service\target\question-service-0.0.1-SNAPSHOT.jar
```
PowerShell:
```powershell
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/questiondb"
$env:SPRING_DATASOURCE_PASSWORD = "yourpass"
java -jar question-service\target\question-service-0.0.1-SNAPSHOT.jar
```

**3. Each service in its own terminal:**
```
java -jar service-registry/target/service-registry-0.0.1-SNAPSHOT.jar
java -jar question-service/target/question-service-0.0.1-SNAPSHOT.jar
java -jar question-service/target/question-service-0.0.1-SNAPSHOT.jar --server.port=8081
java -jar quiz-service/target/quiz-service-0.0.1-SNAPSHOT.jar
java -jar api-gateway/target/api-gateway-0.0.1-SNAPSHOT.jar
```
- Use `\` instead of `/` in CMD/PowerShell if you like; both work for `java -jar`.
- With Maven instead of jars: `mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8081`. In PowerShell quote it: `mvn spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081"`.

Real startup times (JDK 25): registry 4.7 s, question-service 11.1 s (×2), quiz-service 11.3 s, gateway 8.2 s.

**4. Call through the gateway:**

Linux/macOS:
```bash
curl -X POST localhost:8765/quiz-service/quiz/create -H "Content-Type: application/json" \
     -d '{"categoryName":"Java","numQuestions":5,"title":"Java Quiz"}'
curl -X POST localhost:8765/quiz-service/quiz/get/1
curl -X POST localhost:8765/quiz-service/quiz/submit/1 -H "Content-Type: application/json" \
     -d '[{"id":1,"response":"extends"},{"id":3,"response":"false"}]'
```
Command Prompt (escape inner quotes):
```bat
curl -X POST localhost:8765/quiz-service/quiz/create -H "Content-Type: application/json" -d "{\"categoryName\":\"Java\",\"numQuestions\":5,\"title\":\"Java Quiz\"}"
```
PowerShell (`Invoke-RestMethod` avoids the quoting problems of `curl.exe` in 5.1):
```powershell
Invoke-RestMethod -Method Post http://localhost:8765/quiz-service/quiz/create -ContentType "application/json" `
  -Body '{"categoryName":"Java","numQuestions":5,"title":"Java Quiz"}'
Invoke-RestMethod -Method Post http://localhost:8765/quiz-service/quiz/get/1
```

**5. Stop:** use Ctrl+C in each terminal. That is a graceful shutdown, which deregisters from Eureka. Killing the process doesn't (§13).

---

## 16. Beyond the lecture: the rest of the toolbox

| Concern | Spring tool | Idea |
|---|---|---|
| Central configuration | **Spring Cloud Config** server (Git-backed) + `spring.config.import=configserver:` | one place for all services' properties, per environment; refresh without rebuild |
| Distributed tracing | **Micrometer Tracing** + Zipkin/Jaeger/OpenTelemetry (Sleuth was replaced in Boot 3) | a trace id flows through gateway → quiz → question; see one request across services |
| Metrics / health | Actuator + Prometheus + Grafana | `/actuator/health` per instance; alert on errors |
| Central logging | ELK / Loki | logs from all instances in one place, searchable by trace id |
| Async communication | Kafka / RabbitMQ (**part 27**) | events instead of synchronous calls; looser coupling, no cascade failures |
| Security | gateway validates JWT/OAuth2 (parts 18–19); services are resource servers | single sign-on across services |
| Packaging & running | Docker images (part 22), **Docker Compose** locally, **Kubernetes** in prod | K8s provides discovery (Services/DNS), load balancing, health checks, restarts: often replacing Eureka and the LB |
| Data consistency | Saga pattern, outbox pattern | replaces distributed transactions |
| API contracts | OpenAPI, consumer-driven contracts (Spring Cloud Contract) | catch breaking changes between services |

A Docker Compose sketch (expected; Docker is not installed on this machine):
```yaml
services:
  registry:  { image: service-registry, ports: ["8761:8761"] }
  question:
    image: question-service
    environment:
      EUREKA_CLIENT_SERVICEURL_DEFAULTZONE: http://registry:8761/eureka/
      SPRING_DATASOURCE_URL: jdbc:postgresql://db:5432/questiondb
  quiz:
    image: quiz-service
    environment:
      EUREKA_CLIENT_SERVICEURL_DEFAULTZONE: http://registry:8761/eureka/
  gateway:   { image: api-gateway, ports: ["8765:8765"], environment: { EUREKA_CLIENT_SERVICEURL_DEFAULTZONE: "http://registry:8761/eureka/" } }
  db:        { image: postgres:18, environment: { POSTGRES_PASSWORD: example } }
```
Inside containers `localhost` means *the container itself*, so every client must point at `registry:8761`.

---

## 17. Spring Cloud today (checked on Maven Central, December 2026)

| | Lecture (2023) | Now |
|---|---|---|
| Release train | 2022.0.3 (Boot 3.1) | **2026.0.1** latest (Boot 4.x line; 2025.1.x also current) |
| Gateway starter | `spring-cloud-starter-gateway` | **`spring-cloud-starter-gateway-server-webflux`** (reactive) or **`…-gateway-server-webmvc`** (servlet). The old artifact stopped at **4.3.5**; the new ones are at **5.1.1** |
| Gateway properties | `spring.cloud.gateway.discovery.locator.*`, `spring.cloud.gateway.routes` | moved under **`spring.cloud.gateway.server.webflux.*`** (e.g. `…server.webflux.discovery.locator.enabled`) |
| Eureka / OpenFeign starters | 4.0.x | 5.1.1 (Resilience4j circuit-breaker starter 5.1.0) |
| Feign | active | feature-complete; HTTP interfaces recommended |

The property rename was introduced with the new gateway artifacts. Old names log a deprecation warning where still supported. Check the [Spring Cloud Gateway docs](https://docs.spring.io/spring-cloud-gateway/reference/) for your version before copying the lecturer's properties to a Boot 4 project.

---

## 18. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| Client log: `Cannot execute request on any known server` / `Connection refused … :8761` | registry not running (or a server trying to register with itself) | start registry first; set the two `false` properties on the server |
| `Load balancer does not contain an instance for the service QUESTION-SERVICE` (503) | name not registered **yet** (caches) or wrong `spring.application.name` | wait ~30–60 s; check the dashboard; names must match |
| 500 + `RetryableException: Connection refused` | registry still lists a dead instance (§13) | graceful shutdown, retries, circuit breaker, shorter leases in dev |
| `No qualifying bean of type QuizInterface` | `@EnableFeignClients` missing or interface outside scanned package | add it / `basePackages` |
| Feign 404 | interface path missing the class-level prefix (`question/…`) | copy the full path |
| Gateway 404 | wrong case in service id, service not registered, missing route | lowercase with `lower-case-service-id=true`; check `/actuator/gateway/routes` |
| Gateway fails to start: Spring MVC found on classpath | `spring-boot-starter-web` added to a reactive gateway | remove it (or use `gateway-server-webmvc`) |
| `Port 8080 was already in use` | second instance without a new port | `--server.port=8081` |
| `duplicate key value violates unique constraint` on insert | sequence behind explicit ids | `setval` (§12) |
| "Spring Boot [x] is not compatible with this Spring Cloud release train" | Boot / Cloud version mismatch | use the matching train |
| Red EMERGENCY banner on the dashboard | self-preservation (§13) | normal in dev with few instances |

---

## Quick Revision

| Concept | One-liner |
|---|---|
| Monolith | one deployable; simple, but scales and deploys as a whole |
| Microservice | small, independently deployable service owning one capability and its own data |
| Database per service | quizdb stores question **ids**; no cross-DB joins/transactions |
| Spring Cloud release train | BOM (`spring-cloud-dependencies`) matched to your Boot version |
| `spring.application.name` | the service's name in Eureka (shown upper-case) |
| Eureka server | `@EnableEurekaServer`, port 8761, `register-with-eureka=false`, `fetch-registry=false` |
| Eureka client | add starter + app name → registers (status 204), heartbeats every 30 s |
| Discovery delays | server cache 30 s, client fetch 30 s, LB cache 35 s, lease 90 s |
| Self-preservation | too few renewals → Eureka stops evicting; dead instances stay listed |
| OpenFeign | `@EnableFeignClients` + `@FeignClient("QUESTION-SERVICE")` interface → generated HTTP client |
| Spring Cloud LoadBalancer | client-side, round-robin by default (8080=3, 8081=3) |
| `local.server.port` | the actual port, read from `Environment` |
| API Gateway | single entry; reactive (Netty); routes `lb://SERVICE` |
| Discovery locator | auto routes `/{service-id}/**`; `lower-case-service-id=true` → lowercase URLs |
| Explicit routes | id + uri + predicates + filters (`Path=/quiz/**`) |
| Resilience | timeouts, retry on next instance, circuit breaker (Resilience4j), fallback, bulkhead |
| Other tools | Config Server, Micrometer Tracing/Zipkin, Actuator, Kafka, Docker Compose, Kubernetes |
| Today | Spring Cloud 2026.0.x; gateway is `…gateway-server-webflux/webmvc`, properties under `spring.cloud.gateway.server.webflux` |

---

## Check Yourself

1. Give three advantages and three costs of microservices compared with a monolith.
<details><summary>Answer</summary>Advantages: independent deployment, scaling only the busy service, technology choice per service, failure isolation, team autonomy. Costs: network calls that can fail or be slow, no cross-service transactions or joins, a lot of infrastructure (discovery, gateway, config, tracing), harder debugging and testing.</details>

2. Why does `Quiz` store `List<Integer> questionIds` instead of `List<Question>`?
<details><summary>Answer</summary>Questions live in another service's database (questiondb). With database-per-service, quizdb can't have a foreign key or join to it, so the quiz keeps ids and asks question-service for the details over HTTP.</details>

3. What does `@ElementCollection` create in quizdb?
<details><summary>Answer</summary>A separate table <code>quiz_question_ids</code> (quiz_id, question_ids) holding the list values, as seen in the real run (quiz 1 → 4, 3, 5, 8, 9).</details>

4. What problems does a service registry solve that a hard-coded `http://localhost:8080` doesn't?
<details><summary>Answer</summary>Changing hosts and ports, multiple instances to balance across, and instances coming and going. Callers look services up by name and get the current list.</details>

5. Why does the Eureka server set `register-with-eureka=false` and `fetch-registry=false`?
<details><summary>Answer</summary>It contains a Eureka client too. A standalone registry should neither register itself nor fetch from a peer, otherwise it logs connection errors trying to reach another registry.</details>

6. How did the clients know where Eureka was without any `defaultZone` setting?
<details><summary>Answer</summary>The default is <code>http://localhost:8761/eureka/</code>, and the registry runs on 8761.</details>

7. All four services logged "registration status: 204", but `/eureka/apps` was empty. Why, and when did they appear?
<details><summary>Answer</summary>The Eureka server serves registry reads from a response cache updated every 30 s. After about 30 s all instances were listed as UP.</details>

8. Why did the 8080 instance appear as `ANKIT:question-service` without a port?
<details><summary>Answer</summary>The default instance id uses the <code>server.port</code> property. It was never set (8080 is just the default), so the port part is empty. The 8081 instance was started with <code>--server.port=8081</code>.</details>

9. What does `@FeignClient("QUESTION-SERVICE")` do at runtime when you call `getQuestionsForQuiz("Java", 5)`?
<details><summary>Answer</summary>A generated proxy looks up QUESTION-SERVICE via the discovery client, Spring Cloud LoadBalancer picks an instance, and it sends <code>GET http://host:port/question/generate?categoryName=Java&amp;numQuestions=5</code> and decodes the JSON into <code>List&lt;Integer&gt;</code>.</details>

10. How did the lecturer show load balancing, and what was the real result here?
<details><summary>Answer</summary>Run a second question-service on 8081 and print <code>environment.getProperty("local.server.port")</code> in <code>getQuestions</code>. Six calls to <code>quiz/get/1</code> printed 8080 three times and 8081 three times (round-robin).</details>

11. Client-side vs server-side load balancing?
<details><summary>Answer</summary>Client-side: the caller holds the instance list and picks one (Spring Cloud LoadBalancer in quiz-service). Server-side: the caller sends to one address and a separate load balancer (nginx, AWS ALB) picks.</details>

12. Why does the gateway start on Netty and not Tomcat?
<details><summary>Answer</summary>Spring Cloud Gateway (the webflux variant) is built on Spring WebFlux / Project Reactor, which runs on Netty. Adding <code>spring-boot-starter-web</code> breaks it.</details>

13. With the lecturer's gateway config, which URL works: `/QUESTION-SERVICE/question/allQuestions` or `/question-service/question/allQuestions`?
<details><summary>Answer</summary>Only the lowercase one (16 questions). The uppercase one returned 404 because <code>lower-case-service-id=true</code>.</details>

14. Write an explicit gateway route so that `/quiz/**` goes to quiz-service.
<details><summary>Answer</summary><code>spring.cloud.gateway.routes[0].id=quiz</code>, <code>…uri=lb://QUIZ-SERVICE</code>, <code>…predicates[0]=Path=/quiz/**</code> (under <code>spring.cloud.gateway.server.webflux.routes</code> in new versions).</details>

15. Why did `POST /question/add` fail with "Key (id)=(1) already exists", and how was it fixed?
<details><summary>Answer</summary>The SQL file inserted ids 1–16 explicitly, so the SERIAL sequence was still at 1. <code>SELECT setval('question_id_seq', (SELECT MAX(id) FROM question));</code> fixed it: the retest returned 201 with new id 17.</details>

16. `submit/999` returned 200 with a score. What's wrong?
<details><summary>Answer</summary><code>calculateResult</code> ignores the quiz id and just scores whatever responses are sent. It should load the quiz (404 if missing) and check the answers belong to its questions.</details>

17. After killing the 8081 instance, about half the calls failed for 150 s. Explain why.
<details><summary>Answer</summary>Round-robin keeps picking the cached dead instance. Eureka only expires a lease after 90 s, and here self-preservation was on ("Lease expiration enabled false", renewals 6 below threshold 8), so it didn't evict at all. Caller-side caches add more delay.</details>

18. What is Eureka self-preservation and why does it exist?
<details><summary>Answer</summary>When heartbeats fall below about 85% of the expected rate, Eureka assumes a network partition rather than many dead instances and stops evicting, so it doesn't wipe out healthy registrations. On a small dev setup a single crash triggers it.</details>

19. Name three ways to make quiz-service survive a dead question instance.
<details><summary>Answer</summary>Retry on the next instance (Spring Cloud LoadBalancer retry + spring-retry, idempotent calls only); a circuit breaker with fallback (Resilience4j, <code>spring.cloud.openfeign.circuitbreaker.enabled=true</code>, <code>@FeignClient(fallback=…)</code>); timeouts; health-check-based instance lists; graceful shutdown so instances deregister.</details>

20. Describe the three circuit breaker states.
<details><summary>Answer</summary>Closed: calls pass and failures are counted. Open: after the failure threshold, calls fail fast or go to the fallback. Half-open: after the wait time a few trial calls go through; success closes the breaker, failure opens it again.</details>

21. What changed in Spring Cloud Gateway since the lecture?
<details><summary>Answer</summary>The starter is now <code>spring-cloud-starter-gateway-server-webflux</code> (or <code>-webmvc</code>); the old <code>spring-cloud-starter-gateway</code> ended at 4.3.5. Properties moved under <code>spring.cloud.gateway.server.webflux.*</code>. The current train is 2026.0.x on the Boot 4 line.</details>

22. On Kubernetes, which parts of this lecture's stack might you not need?
<details><summary>Answer</summary>Eureka and client-side load balancing: Kubernetes Services provide DNS-based discovery and load balancing, and readiness/liveness probes remove dead pods. A gateway or ingress is still used.</details>
