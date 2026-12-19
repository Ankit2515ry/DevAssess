# Spring REST API Using Spring Boot

- **Video:** [starts at 37:38:20](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=135500s)
- **Lecturer's code:** [navinreddy20/spring6yt](https://github.com/navinreddy20/spring6yt):

| Project | Covers |
|---|---|
| `Part13-Spring Boot Web` | Web project from Initializr (Spring Web + DevTools), `HomeController`, `LoginController`, `@RestController`, `@RequestMapping` |
| `Part14-Spring MVC and Layers` | MVC, layers and packages (`controller`, `service`, `model`), Lombok `Product`, `ProductService`, `GET /products` returning JSON |
| `Part15-Spring Web Http Methods GET and POST` | `@GetMapping`, `@PathVariable`, `@PostMapping`, `@RequestBody`, `new ArrayList<>(...)` |
| `Part16-Spring Web PUT and DELETE` | `@PutMapping`, `@DeleteMapping`: full CRUD |

- **Related notes:** REST theory (resources, HTTP methods, status codes, JSON, idempotency), a full test of Part15/16 with its bugs, and a corrected CRUD API with validation and error handling are already in [09_rest_api_web_services.md](09_rest_api_web_services.md). This file covers the Spring Boot side: how a web app is built, how a request travels through Spring MVC, the layers, DevTools, and the new things found when running Part13–15.
- **Tested here with:** JDK 25, the lecturer's projects (Spring Boot 3.3.2, Lombok fix from 09 section 25). All outputs below are from real runs.

---

## 1. From servlets to Spring Boot web

In the Servlets part you: installed Tomcat, wrote a class extending `HttpServlet`, mapped it in `web.xml` or with `@WebServlet`, built a WAR and deployed it. With Spring Boot:

| Servlets/JSP way | Spring Boot way |
|---|---|
| Install and start Tomcat separately | Tomcat is **embedded** in the app (a dependency) |
| One servlet class per URL, `doGet`/`doPost` | One `DispatcherServlet` for everything; you write plain methods with `@GetMapping` etc. |
| Read parameters with `req.getParameter("num1")` (Strings) | Method parameters: `@PathVariable int id`, `@RequestBody Product p` (converted for you) |
| Write the response with `res.getWriter().println(...)` | `return` an object; Jackson writes JSON |
| `web.xml` mapping | Annotations |
| Build a WAR, copy to `webapps` | `mvnw spring-boot:run` or `java -jar app.jar` |

Spring Boot still uses servlets underneath (`jakarta.servlet.http.HttpServlet` shows up in every stack trace), but you never write one.

---

## 2. Creating the web project (Part13)

**start.spring.io**: Maven, Java, Group `com.telusko`, Artifact `Part13-simpleWebApp`, Packaging Jar, Java 21 (use your JDK), dependencies:

| Dependency | Starter | Why |
|---|---|---|
| **Spring Web** | `spring-boot-starter-web` (Boot 3) / `spring-boot-starter-webmvc` (Boot 4) | Spring MVC + embedded Tomcat + Jackson |
| **Spring Boot DevTools** | `spring-boot-devtools` | Auto-restart while developing (section 7) |
| **Lombok** (from Part14) | `lombok` | Generates getters/setters/constructors |

The generated `pom.xml` (Part14):

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.3.2</version>
</parent>
<properties>
    <java.version>21</java.version>
</properties>
<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-devtools</artifactId>
        <scope>runtime</scope>
        <optional>true</optional>          <!-- not passed on to projects that depend on this one -->
    </dependency>
    <dependency>
        <groupId>org.projectlombok</groupId>
        <artifactId>lombok</artifactId>
        <optional>true</optional>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-test</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>
```

What `spring-boot-starter-web` pulls in (see it with `mvnw dependency:tree`):

```
spring-boot-starter-web
├── spring-boot-starter            (core, auto-configuration, logging with Logback)
├── spring-boot-starter-json       (Jackson: Java objects ↔ JSON)
├── spring-boot-starter-tomcat     (embedded Tomcat)
├── spring-web                     (HTTP basics, message converters, RestClient)
└── spring-webmvc                  (DispatcherServlet, @Controller, @GetMapping ...)
```

Main class (generated):

```java
@SpringBootApplication
public class Part13SimpleWebAppApplication {
    public static void main(String[] args) {
        SpringApplication.run(Part13SimpleWebAppApplication.class, args);
    }
}
```

Because `spring-boot-starter-web` is on the classpath, `SpringApplication.run` creates a **web** application context and starts Tomcat, so the program keeps running and waits for requests. (The Part06/07 apps in the Spring Framework part had no web starter and exited after `main`.)

### What the startup log says

Real log of the lecturer's Part14 app (port changed to 8097 for testing; the default is 8080):

```
INFO ... [restartedMain] .e.DevToolsPropertyDefaultsPostProcessor : Devtools property defaults active! Set 'spring.devtools.add-properties' to 'false' to disable
INFO ... [restartedMain] o.s.b.w.embedded.tomcat.TomcatWebServer  : Tomcat initialized with port 8097 (http)
INFO ... [restartedMain] w.s.c.ServletWebServerApplicationContext : Root WebApplicationContext: initialization completed in 767 ms
INFO ... [restartedMain] o.s.b.d.a.OptionalLiveReloadServer       : LiveReload server is running on port 35729
INFO ... [restartedMain] o.s.b.w.embedded.tomcat.TomcatWebServer  : Tomcat started on port 8097 (http) with context path '/'
INFO ... [restartedMain] c.telusko.Part13SimpleWebAppApplication  : Started Part13SimpleWebAppApplication in 1.417 seconds
--- first request arrives ---
INFO ... [nio-8097-exec-1] o.a.c.c.C.[Tomcat].[localhost].[/]       : Initializing Spring DispatcherServlet 'dispatcherServlet'
INFO ... [nio-8097-exec-1] o.s.web.servlet.DispatcherServlet        : Completed initialization in 1 ms
```

- `restartedMain` is DevTools' restart thread (without DevTools it's `main`).
- `nio-8097-exec-1`: a Tomcat worker thread; each request runs on one of these (up to 200 by default).
- The `DispatcherServlet` is initialised on the **first request**, not at startup (servlet lazy loading, as in the Servlets part: `init()` runs on first use).

---

## 3. How a request travels through Spring MVC

```
Browser/Postman ──GET /products──► Tomcat (embedded, port 8080)
                                      │ filters (encoding, form content, ...)
                                      ▼
                              DispatcherServlet          ← the ONE servlet: "front controller"
                                      │ 1. HandlerMapping: which method handles GET /products?
                                      │    → ProductController.getProducts()
                                      │ 2. HandlerAdapter: call it, converting inputs
                                      │    (@PathVariable, @RequestBody via Jackson)
                                      ▼
                        ProductController.getProducts()   ← your code
                                      │ calls
                                      ▼
                        ProductService.getProducts()      ← your code
                                      │ returns List<Product>
                                      ▼
                              DispatcherServlet
                                      │ 3a. @RestController / @ResponseBody:
                                      │     HttpMessageConverter (Jackson) → JSON body
                                      │ 3b. plain @Controller:
                                      │     ViewResolver → find a page (JSP/Thymeleaf) → HTML
                                      ▼
                                 HTTP response
```

| Piece | Role |
|---|---|
| **`DispatcherServlet`** (`org.springframework.web.servlet`, since Spring 1.0) | Front controller: receives every request and coordinates the rest. Spring Boot registers it automatically for `/` |
| `HandlerMapping` | Finds the controller method for URL + HTTP method (built from your `@RequestMapping`s) |
| `HandlerAdapter` | Calls the method, resolving its arguments |
| `HttpMessageConverter` | Converts request bodies to objects and return values to the response body (Jackson for JSON, String converter for text) |
| `ViewResolver` | For views: turns a name like `"index"` into a page |
| Exception resolvers | Turn exceptions into error responses (400, 404, 405, 500…) |

You can see the chain in any error stack trace from the tests: `DispatcherServlet.doDispatch` → `FrameworkServlet.doGet` → `jakarta.servlet.http.HttpServlet.service` → Tomcat's `ApplicationFilterChain`.

---

## 4. The first controllers (Part13)

```java
@RestController
public class HomeController {

    @RequestMapping("/")
    public String greet() {
        return "Hi, Welcome to Telusko!!!";
    }

    @RequestMapping("/about")
    public String about() {
        return "We don't teach, we Educate!!";
    }
}

@RestController
public class LoginController {

    @RequestMapping("/login")
    public String login() {
        return "Login Page..";
    }
}
```

Real responses:

```
GET    /         → 200 text/plain;charset=UTF-8   Hi, Welcome to Telusko!!!
GET    /about    → 200 text/plain;charset=UTF-8   We don't teach, we Educate!!
DELETE /login    → 200 text/plain;charset=UTF-8   Login Page..
```

- A `String` return value is sent as **plain text**; an object/list is sent as **JSON** (section 9).
- `@RequestMapping` without `method` accepts **every** HTTP method: even `DELETE /login` worked. That's why Part15 switches to `@GetMapping`/`@PostMapping`.
- Several controller classes are fine; each is a bean found by component scanning.

---

## 5. `@Controller` vs `@RestController` (tested)

```java
@Controller
public class PlainController {

    @RequestMapping("/plain")            // no @ResponseBody: the String is a VIEW NAME
    public String plain() {
        return "Hi from @Controller";
    }

    @RequestMapping("/plain-body")
    @ResponseBody                         // the String IS the response
    public String plainBody() {
        return "Hi from @Controller + @ResponseBody";
    }
}
```

```
GET /plain       → 404 {"status":404,"error":"Not Found","path":"/plain"}
GET /plain-body  → 200 Hi from @Controller + @ResponseBody
```

With plain `@Controller`, Spring treated `"Hi from @Controller"` as the **name of a page** to show, didn't find one, and answered 404. `@ResponseBody` (or `@RestController` on the class) says "the return value is the body".

| | `@Controller` | `@RestController` |
|---|---|---|
| Since | Spring 2.5 | Spring 4.0 |
| Return value means | View name (JSP/Thymeleaf template) | Response body (text/JSON) |
| Use for | Server-rendered web pages (MVC with views) | REST APIs for React/mobile/other servers |
| Equivalent | — | `@Controller` + `@ResponseBody` on every method |

Server-rendered pages with Spring MVC use a template engine: **Thymeleaf** (`spring-boot-starter-thymeleaf`, templates in `src/main/resources/templates/`) or JSP (needs extra setup with embedded Tomcat). A `Model` parameter carries data to the page:

```java
@Controller
public class PageController {
    @GetMapping("/hello")
    public String hello(Model model) {
        model.addAttribute("name", "Navin");
        return "hello";            // → templates/hello.html, uses ${name}
    }
}
```

Static files (HTML, CSS, JS, images) go in `src/main/resources/static/` and are served as they are: `static/index.html` → `http://localhost:8080/`.

---

## 6. Error responses and the Whitelabel Error Page

Request to an unmapped URL, real results:

| Client | Response |
|---|---|
| curl/Postman (`Accept: */*`) | `404 application/json` `{"timestamp":"...","status":404,"error":"Not Found","trace":"...NoResourceFoundException: No static resource nothing...","message":"No static resource nothing.","path":"/nothing"}` |
| Browser (`Accept: text/html`) | `<h1>Whitelabel Error Page</h1><p>This application has no explicit mapping for /error, so you are seeing this as a fallback.</p> ... (type=Not Found, status=404)` |

- Spring Boot forwards errors to its built-in `/error` endpoint (`BasicErrorController`), which answers HTML for browsers and JSON for API clients.
- "No static resource nothing": when no controller matches, Spring tries to serve a static file with that name, then gives up with 404.
- The **`trace`** (full stack trace) and `message` appear because **DevTools** turns on development defaults (`server.error.include-stacktrace=always`, `include-message=always`). In a packaged JAR without DevTools, the 500 response showed only `{"timestamp":...,"status":500,"error":"Internal Server Error","path":"/products"}`. Never expose stack traces in production.
- Replace the Whitelabel page with your own `templates/error.html` or `static/error/404.html`, turn it off with `server.error.whitelabel.enabled=false`, or return structured errors with `@RestControllerAdvice` + `ProblemDetail` ([09](09_rest_api_web_services.md) section 17).

---

## 7. Spring Boot DevTools

`spring-boot-devtools` makes development faster:

| Feature | What it does |
|---|---|
| **Automatic restart** | When compiled classes on the classpath change, the app restarts in about a second (a "restart" class loader reloads only your classes, not the libraries) |
| **LiveReload** | Server on port 35729 that can tell a browser extension to refresh the page |
| **Development property defaults** | Template caching off, detailed error output (`include-stacktrace=always`), more web logging hints |
| Disabled in production | Not active when running a packaged `java -jar` (it detects that), and `optional` in the pom |

Real test: app running with `mvnw spring-boot:run`, changed the text in `HomeController` and recompiled (`mvn compile`):

```
Started Part13SimpleWebAppApplication in 1.417 seconds      ← first start
Started Part13SimpleWebAppApplication in 0.329 seconds      ← restart (faster)
Started Part13SimpleWebAppApplication in ...                ← a second restart
GET / → Hi, Welcome to Telusko (changed)!!!
```

It restarted **twice**. The first restart started while Maven was still writing `.class` files, so for a moment `GET /` returned 404. Then it restarted again with all classes. So if you see a strange 404 right after saving, wait a second.

DevTools reacts to **compiled classes**, not to saving the `.java` file:
- **VS Code**: the Java extension compiles on save, so saving triggers the restart.
- **IntelliJ IDEA**: compiles only on Build (`Ctrl+F9`). For automatic restarts turn on *Settings → Build, Execution, Deployment → Compiler → Build project automatically* and *Settings → Advanced Settings → Allow auto-make to start even if developed application is currently running*.
- Terminal: run `mvnw compile` in a second terminal.

---

## 8. MVC and layers (Part14)

**MVC** (Model–View–Controller) splits a web app into:

| Part | Responsibility | In Part14 |
|---|---|---|
| **Model** | The data | `Product` |
| **View** | How data is shown | None in a REST API: JSON is the "view"; the React frontend renders it |
| **Controller** | Receives requests, calls logic, returns the response | `ProductController` |

Plus layers so each class has one job:

```
          ┌───────────────────────┐
Request ─►│ Controller (@RestController) │  HTTP: URLs, methods, status codes, JSON in/out
          └──────────┬────────────┘
                     ▼
          ┌───────────────────────┐
          │ Service (@Service)     │  Business logic: rules, calculations, calling repositories
          └──────────┬────────────┘
                     ▼
          ┌───────────────────────┐
          │ Repository (@Repository)│ Data access (next parts: Spring JDBC, Spring Data JPA)
          └──────────┬────────────┘
                     ▼
                  Database
   Model (Product) objects travel between the layers.
```

Packages (Part14):

```
com.telusko
├── Part13SimpleWebAppApplication.java      @SpringBootApplication (component scan starts here)
├── controller/
│   ├── HomeController.java
│   ├── LoginController.java
│   └── ProductController.java
├── model/
│   └── Product.java
└── service/
    └── ProductService.java
```

Sub-packages of `com.telusko` are scanned automatically. A controller placed in, say, `com.other` would never be found, and its URLs would give 404.

Why layers? The controller stays thin and HTTP-only; the service can be reused (from another controller, a scheduled job, a test); the data layer can change (ArrayList → JDBC → JPA) without touching the controller. That's exactly what happens in the next parts.

---

## 9. Model with Lombok, service, and `GET /products` (Part14)

```java
@Data                   // getters, setters, toString, equals, hashCode
@AllArgsConstructor     // Product(int prodId, String prodName, int price)
@NoArgsConstructor      // Product()  (Jackson needs it for @RequestBody)
@Component
public class Product {
    private int prodId;
    private String prodName;
    private int price;
}
```

- **Lombok** generates that code at compile time (an annotation processor). The IDE needs Lombok support: built into IntelliJ; in VS Code the Java extension (Red Hat) supports it. On **JDK 23+** with old Lombok versions, compiling fails until you use a newer Lombok and `-Dmaven.compiler.proc=full` ([09](09_rest_api_web_services.md) section 25). JDK 25 also prints harmless warnings like `sun.misc.Unsafe::objectFieldOffset has been called by lombok.permit.Permit`.
- `@Component` on `Product` isn't needed: Spring doesn't need to manage products; Jackson and the service create them. (It even creates one useless empty `Product` bean.)

```java
@Service
public class ProductService {

    List<Product> products = Arrays.asList(new Product(101, "Iphone", 50000),
            new Product(102, "Canon Camera", 70000), new Product(103, "Shure Mic", 10000));

    public List<Product> getProducts() {
        return products;
    }
}

@RestController
public class ProductController {

    @Autowired
    ProductService service;

    @RequestMapping("/products")
    public List<Product> getProducts() {
        return service.getProducts();
    }
}
```

Real response:

```
GET /products → 200 application/json
[{"prodId":101,"prodName":"Iphone","price":50000},{"prodId":102,"prodName":"Canon Camera","price":70000},{"prodId":103,"prodName":"Shure Mic","price":10000}]
```

Jackson turned `List<Product>` into a JSON array, using the Lombok getters (`getProdName()` → `"prodName"`). The controller never mentions JSON.

---

## 10. Why Part15 changed `Arrays.asList` to `new ArrayList<>(...)` (tested)

I put Part14's `Arrays.asList(...)` back into Part15's service and sent a POST:

```
POST /products {"prodId":104,"prodName":"Laptop","price":90000}
→ 500 {"timestamp":"...","status":500,"error":"Internal Server Error","path":"/products"}
log: Servlet.service() for servlet [dispatcherServlet] ... threw exception
     [Request processing failed: java.lang.UnsupportedOperationException] with root cause
     java.lang.UnsupportedOperationException: null
```

`Arrays.asList` returns a **fixed-size** list backed by an array: `set` works, but `add`/`remove` throw `UnsupportedOperationException`. An uncaught exception in a controller = **500**.

| Creation | add/remove | set | Notes |
|---|---|---|---|
| `Arrays.asList(a, b, c)` | ✘ | ✔ | Fixed size, view over an array |
| `List.of(a, b, c)` (Java 9) | ✘ | ✘ | Fully immutable; no nulls |
| `new ArrayList<>(Arrays.asList(a, b, c))` | ✔ | ✔ | Lecturer's fix (Part15) |
| `new ArrayList<>(List.of(a, b, c))` | ✔ | ✔ | Same, modern style |

---

## 11. GET by id and POST (Part15)

```java
@RestController
public class ProductController {

    @Autowired
    ProductService service;

    @GetMapping("/products")
    public List<Product> getProducts() {
        return service.getProducts();
    }

    @GetMapping("/products/{prodId}")
    public Product getProductById(@PathVariable int prodId) {
        return service.getProductById(prodId);
    }

    @PostMapping("/products")
    public void addProduct(@RequestBody Product prod) {
        service.addProduct(prod);
    }
}
```

```java
public Product getProductById(int prodId) {
    return products.stream()
            .filter(p -> p.getProdId() == prodId)
            .findFirst()
            .orElse(new Product(100, "No Item", 0));
}

public void addProduct(Product prod) {
    products.add(prod);
}
```

- `{prodId}` in the path + `@PathVariable int prodId` (same name, or `@PathVariable("prodId") int id`). `/products/abc` → 400.
- `@RequestBody`: Jackson builds a `Product` from the JSON body (no-arg constructor + setters). The request must have `Content-Type: application/json`; form data gives 415.
- The `stream().filter().findFirst().orElse(...)` chain is the Streams API from Core Java: `findFirst` returns `Optional<Product>`, `orElse` gives a fallback.
- With Boot 3 / Jackson 2, missing fields get defaults: `{"prodName":"NoIdNoPrice"}` would be stored with `prodId 0, price 0`.

Tested behaviour and its problems (200 + "No Item" instead of 404, POST answers 200 with an empty body instead of 201) are in [09](09_rest_api_web_services.md) section 13.

### Sending a POST from Postman (the lecturer's tool)

1. Method **POST**, URL `http://localhost:8080/products`.
2. **Body → raw → JSON**: `{"prodId":104,"prodName":"Laptop","price":90000}`.
3. **Send** → `200 OK`, empty body. Then GET `/products` shows four products.

curl/PowerShell versions for every method: [09](09_rest_api_web_services.md) section 12.

---

## 12. PUT and DELETE (Part16): full CRUD

```java
//update product
@PutMapping("/products")
public void updateProduct(@RequestBody Product prod) {
    service.updateProduct(prod);
}

//delete product
@DeleteMapping("/products/{prodId}")
public void deleteProduct(@PathVariable int prodId) {
    service.deleteProduct(prodId);
}
```

| CRUD | Method + URL | Body | Lecturer's response |
|---|---|---|---|
| Create | `POST /products` | product JSON | 200, empty |
| Read all | `GET /products` | — | 200, JSON array |
| Read one | `GET /products/{prodId}` | — | 200, product (or "No Item") |
| Update | `PUT /products` | product JSON with existing `prodId` | 200, empty |
| Delete | `DELETE /products/{prodId}` | — | 200, empty |

Known problem from testing: the service's `int index = 0` makes PUT/DELETE of a **missing** id overwrite/delete the **first** product. Fix and a corrected version with `ResponseEntity`, 201/204/404, validation and `ProblemDetail`: [09](09_rest_api_web_services.md) sections 13–17. In the later e-commerce project (Part24+), the lecturer moves to `@RequestMapping("/api")`, `ResponseEntity` and a real database.

---

## 13. Request mapping in detail

The shortcut annotations (Spring 4.3) and what they stand for:

| Annotation | Same as |
|---|---|
| `@GetMapping("/x")` | `@RequestMapping(value = "/x", method = RequestMethod.GET)` |
| `@PostMapping` | `method = RequestMethod.POST` |
| `@PutMapping` | `method = RequestMethod.PUT` |
| `@PatchMapping` | `method = RequestMethod.PATCH` |
| `@DeleteMapping` | `method = RequestMethod.DELETE` |

`@RequestMapping` attributes (also usable on the shortcuts):

| Attribute | Example | Meaning |
|---|---|---|
| `value` / `path` | `"/products"`, `{"/products", "/items"}` | URL(s) |
| `method` | `RequestMethod.GET` | HTTP method(s) |
| `produces` | `"application/json"` | Response type; must match the client's `Accept` (else 406) |
| `consumes` | `"application/json"` | Request body type; must match `Content-Type` (else 415) |
| `params` | `"version=2"` | Only if a query parameter is present/has a value |
| `headers` | `"X-API-Key"` | Only if a header is present |

Class-level `@RequestMapping("/api")` + method-level `@GetMapping("/products")` = `/api/products`.

URL patterns: `/products/{id}`, `/products/{id}/reviews/{reviewId}`, `/files/**` (any depth), `/products/{id:\\d+}` (regex: digits only).

### Ways to read the request

| Annotation / type | Reads | Example |
|---|---|---|
| `@PathVariable` | path segment | `/products/{id}` |
| `@RequestParam` | query string / form field | `/products?maxPrice=500`, `required = false`, `defaultValue = "0"` |
| `@RequestBody` | whole body (JSON → object) | `@RequestBody Product p` |
| `@RequestHeader` | a header | `@RequestHeader("Authorization") String auth` |
| `@CookieValue` | a cookie | `@CookieValue("JSESSIONID") String id` |
| `@ModelAttribute` | form fields → object (HTML forms) | `@ModelAttribute Product p` |
| `MultipartFile` + `@RequestPart` | uploaded file | product image upload in the lecturer's Part25 |
| `HttpServletRequest` / `HttpServletResponse` | raw servlet objects (as in the Servlets part) | rarely needed |

### Return types

| Return | Response |
|---|---|
| `String` | `text/plain` body (in `@RestController`) |
| Object / `List` / `Map` / record | JSON via Jackson, 200 |
| `void` | 200 with empty body (lecturer's POST/PUT/DELETE) |
| `ResponseEntity<T>` | You choose status, headers, body (201, 204, 404…) |
| `ProblemDetail` | RFC 9457 error JSON |

---

## 14. `application.properties` settings for web apps

```properties
spring.application.name=Part13-simpleWebApp   # generated; shown in every log line [Part13-simpleWebApp]
server.port=8080                             # change the port
server.servlet.context-path=/shop            # all URLs start with /shop
logging.level.web=DEBUG                      # log every request mapping decision
spring.mvc.problemdetails.enabled=true       # RFC 9457 error bodies
server.error.include-message=always          # what the default error JSON contains
server.error.include-stacktrace=never
spring.jackson.property-naming-strategy=SNAKE_CASE   # prodName → prod_name in JSON
```

Any property can be overridden at startup without editing the file:

```bash
java -jar target/app.jar --server.port=9090                       # command-line argument
SERVER_PORT=9090 java -jar target/app.jar                          # environment variable (Linux)
```
```bat
:: Command Prompt (two lines: "set X=9090 && ..." would store "9090 " with a trailing space)
set SERVER_PORT=9090
java -jar target\app.jar
```
```powershell
$env:SERVER_PORT = "9090"; java -jar target\app.jar
```

`application.yml` is the YAML alternative to `.properties` (`server:` then indented `port: 8080`).

---

## 15. Running, stopping, and the "port already in use" trap

| Task | Linux / macOS | Command Prompt | PowerShell |
|---|---|---|---|
| Run (dev, DevTools active) | `./mvnw spring-boot:run` | `mvnw spring-boot:run` | `.\mvnw spring-boot:run` |
| Run on another port | `./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=9090` | same with `mvnw` | `.\mvnw spring-boot:run "-Dspring-boot.run.arguments=--server.port=9090"` |
| Build JAR | `./mvnw clean package` | `mvnw clean package` | `.\mvnw clean package` |
| Run JAR | `java -jar target/Part13-simpleWebApp-0.0.1-SNAPSHOT.jar` | `java -jar target\Part13-...jar` | same as cmd |
| Stop | `Ctrl+C` | `Ctrl+C` | `Ctrl+C` |

(The lecturer's Part14–16 need the Lombok fix on JDK 23+: add `-Dlombok.version=1.18.48 -Dmaven.compiler.proc=full`, quoted in PowerShell.)

**Found while testing:** `spring-boot:run` starts the app in a **separate Java process** (the log showed `java.exe ... com.telusko.Part13SimpleWebAppApplication`, a different PID from Maven's). When I killed only the Maven process, the app **kept running** and kept port 8097 busy. `Ctrl+C` in the terminal, or the IDE's stop button, stops both. If a port stays busy, the next start fails with `Web server failed to start. Port 8080 was already in use.` Find and stop the process (only stop processes you know are yours):

```bash
# Linux / macOS
lsof -i :8080            # shows the PID
kill <PID>
```
```bat
:: Command Prompt
netstat -ano | findstr :8080
taskkill /PID <PID> /F
```
```powershell
# PowerShell
Get-NetTCPConnection -LocalPort 8080 -State Listen | Select-Object OwningProcess
Get-Process -Id <PID>                  # check what it is first
Stop-Process -Id <PID>
```

---

## 16. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| 404 Whitelabel / `No static resource x` | No mapping for that URL: typo, controller outside the main package, missing `@RestController` | Check the URL and packages |
| 404 for a `@Controller` method returning text | String treated as a view name | `@RestController` or `@ResponseBody` |
| 405 Method Not Allowed | Wrong HTTP method for the mapping | Use the mapped method |
| 415 Unsupported Media Type | POST/PUT body not sent as JSON | `Content-Type: application/json` (Postman: Body → raw → JSON) |
| 400 Bad Request | Broken JSON, `/products/abc` for an `int` | Fix the request |
| 500 + `UnsupportedOperationException` | `add`/`remove` on `Arrays.asList`/`List.of` | `new ArrayList<>(...)` |
| 500 + `NullPointerException` in controller | `@Autowired` field null: object made with `new`, or class not a bean | Let Spring create it; add `@Service` |
| `Port 8080 was already in use` | Old run still alive | Stop it (section 15) or change `server.port` |
| Empty `{}` JSON | No getters (Lombok not processed) | Fix Lombok setup / write getters / use records |
| Stack traces in error JSON | DevTools defaults | Normal in dev; never in production |
| Change not visible | DevTools restart not triggered (IntelliJ didn't compile) | Build (`Ctrl+F9`) or enable auto-build |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Spring Boot web | `spring-boot-starter-web` (Boot 3) / `-webmvc` (Boot 4) = Spring MVC + embedded Tomcat + Jackson |
| Startup log | `Tomcat started on port 8080`, `Started ... in x seconds`; DispatcherServlet initialised on first request |
| DispatcherServlet | Front controller: HandlerMapping → HandlerAdapter → your method → message converter / view resolver |
| `@RestController` | `@Controller` + `@ResponseBody`: return value is the body |
| `@Controller` | Return value is a view name; text without a page → 404 |
| `@RequestMapping` | Any HTTP method unless `method` is set; `@GetMapping` etc. restrict it |
| String vs object | String → `text/plain`; object/list → JSON |
| Whitelabel Error Page | Default HTML error page for browsers; JSON for API clients |
| DevTools | Auto-restart on compiled class change, LiveReload (35729), dev defaults (stack traces in errors); off in `java -jar` |
| MVC | Model (data), View (JSON / page), Controller (requests) |
| Layers | Controller → Service → Repository → DB; packages under the main class's package |
| Lombok | `@Data`, `@AllArgsConstructor`, `@NoArgsConstructor`; JDK 23+ needs proc=full |
| Jackson | Getters → JSON keys; no-arg constructor + setters for `@RequestBody` |
| `Arrays.asList` | Fixed size: `add` → `UnsupportedOperationException` → 500 |
| `@PathVariable` / `@RequestBody` | `/products/{prodId}` / JSON body → object |
| CRUD mappings | POST create, GET read, PUT update, DELETE delete |
| `produces` / `consumes` | Must match `Accept` (406) / `Content-Type` (415) |
| `application.properties` | `server.port`, `server.servlet.context-path`, `logging.level.web`; override with `--server.port=` or `SERVER_PORT` |
| `spring-boot:run` | App runs in a forked JVM; stop with Ctrl+C or the JVM keeps the port |

---

## Check Yourself

1. What three main things does `spring-boot-starter-web` add to a project?
<details><summary>Answer</summary>Spring MVC (`spring-webmvc`: DispatcherServlet, annotations), an embedded Tomcat server, and Jackson for JSON (plus the core Boot starter with logging and auto-configuration).</details>

2. Why does a Spring Boot web app keep running after `main`, while the Part06 app exited?
<details><summary>Answer</summary>With the web starter on the classpath, `SpringApplication.run` creates a web application context and starts embedded Tomcat, whose threads wait for requests. Part06 had only `spring-boot-starter`, so nothing kept the JVM alive.</details>

3. Describe the path of `GET /products` from Tomcat to the JSON response.
<details><summary>Answer</summary>Tomcat passes the request through its filters to the DispatcherServlet. A HandlerMapping finds `ProductController.getProducts()`; a HandlerAdapter calls it; the controller calls the service, which returns a `List<Product>`. Because it's a `@RestController`, an HttpMessageConverter (Jackson) writes the list as JSON.</details>

4. When is the DispatcherServlet initialised, and how can you tell?
<details><summary>Answer</summary>On the first request, not at startup. The log shows `Initializing Spring DispatcherServlet 'dispatcherServlet'` on a Tomcat worker thread (`nio-8097-exec-1`) only after the first request arrives.</details>

5. `DELETE /login` returned 200 "Login Page..". Why, and how do you prevent it?
<details><summary>Answer</summary>`@RequestMapping("/login")` without a `method` matches all HTTP methods. Use `@GetMapping("/login")` (or `method = RequestMethod.GET`); other methods then get 405.</details>

6. A `@Controller` method returns `"Hi from @Controller"` and the client gets 404. Why? Give two fixes.
<details><summary>Answer</summary>In a plain `@Controller` the returned String is a view name; Spring looked for a page with that name and found none. Fix: annotate the method with `@ResponseBody`, or use `@RestController` on the class.</details>

7. Why does the same 404 look like JSON in curl but like an HTML "Whitelabel Error Page" in the browser?
<details><summary>Answer</summary>Spring Boot's `/error` handler negotiates content: a browser sends `Accept: text/html` and gets the HTML page; API clients get JSON.</details>

8. The error JSON contained a full `trace`. Where did it come from, and should it be there in production?
<details><summary>Answer</summary>DevTools' development defaults set `server.error.include-stacktrace=always`. In the packaged JAR (no DevTools) the error had no trace. Never expose stack traces in production.</details>

9. What does DevTools do, and why did the test app restart twice?
<details><summary>Answer</summary>Restarts the app automatically when compiled classes change, runs LiveReload, and applies development defaults. The first restart began while Maven was still writing class files (a moment of 404s); a second restart followed once compilation finished.</details>

10. What must you configure in IntelliJ for DevTools restarts on save?
<details><summary>Answer</summary>DevTools watches compiled classes, and IntelliJ compiles only on Build. Enable "Build project automatically" and "Allow auto-make to start even if developed application is currently running" (or press `Ctrl+F9`). VS Code compiles on save already.</details>

11. Explain MVC in a REST API. Where is the "View"?
<details><summary>Answer</summary>Model = data (`Product`), Controller = handles requests (`ProductController`). In a REST API there's no server-side page; the JSON representation is the output, and the frontend (React, mobile) acts as the view.</details>

12. Why split code into controller, service and repository layers?
<details><summary>Answer</summary>Each has one job (HTTP / business logic / data access). Controllers stay thin, services are reusable and testable, and the data layer can change (ArrayList → JDBC → JPA) without touching controllers.</details>

13. Your new controller is in package `com.other` and all its URLs give 404. Why?
<details><summary>Answer</summary>`@SpringBootApplication`'s component scan covers only the main class's package (`com.telusko`) and its sub-packages, so the controller was never created. Move it under `com.telusko`.</details>

14. Which Lombok annotations does the lecturer's `Product` use, and why does Jackson need `@NoArgsConstructor`?
<details><summary>Answer</summary>`@Data` (getters, setters, toString, equals, hashCode), `@AllArgsConstructor`, `@NoArgsConstructor`. For `@RequestBody`, Jackson creates an empty object with the no-arg constructor and then calls the setters.</details>

15. Why did POST fail with 500 when the service used `Arrays.asList`?
<details><summary>Answer</summary>`Arrays.asList` returns a fixed-size list; `add` throws `UnsupportedOperationException`, and an uncaught exception becomes 500. Wrap it: `new ArrayList<>(Arrays.asList(...))`.</details>

16. What do `produces` and `consumes` on a mapping check, and which status codes do mismatches give?
<details><summary>Answer</summary>`produces` must match the client's `Accept` header (else 406 Not Acceptable); `consumes` must match the request's `Content-Type` (else 415 Unsupported Media Type).</details>

17. List four ways a controller method can read data from a request.
<details><summary>Answer</summary>`@PathVariable` (path), `@RequestParam` (query/form), `@RequestBody` (JSON body), `@RequestHeader` (headers); also `@CookieValue`, `@ModelAttribute`, `MultipartFile`, or raw `HttpServletRequest`.</details>

18. Name three ways to run the app on port 9090 without editing the code.
<details><summary>Answer</summary>`server.port=9090` in `application.properties`; `java -jar app.jar --server.port=9090`; environment variable `SERVER_PORT=9090` (or `-Dspring-boot.run.arguments=--server.port=9090` with `spring-boot:run`).</details>

19. After killing the Maven process, port 8097 stayed busy. Why, and how do you find the culprit on Windows?
<details><summary>Answer</summary>`spring-boot:run` runs the app in a separate forked JVM, which survived. In PowerShell: `Get-NetTCPConnection -LocalPort 8097 -State Listen` gives the PID; check it with `Get-Process -Id`, then `Stop-Process -Id`. (cmd: `netstat -ano | findstr :8097`, `taskkill /PID`.)</details>

20. What does a controller method returning `void` send back, and why is that weak for POST and DELETE?
<details><summary>Answer</summary>200 with an empty body. POST should return 201 Created with a `Location` header (and usually the created object); DELETE usually 204 No Content, and both should return 404 for missing ids. Use `ResponseEntity`.</details>
