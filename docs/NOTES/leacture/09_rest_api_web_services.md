# REST API and Web Services

- **Video:** [starts at 32:08:43](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=115723s)
- **Lecturer's code:** [navinreddy20/spring6yt](https://github.com/navinreddy20/spring6yt): `Part13-Spring Boot Web`, `Part15-Spring Web Http Methods GET and POST`, `Part16-Spring Web PUT and DELETE`, `Part23-Project using Spring CORS Error in Spring Boot`, `Part24-Project using Spring Response Entity and GetById` (Part25 to Part28 extend the same e-commerce project after ORM/JPA).
- **Tested here with:** JDK 25, Spring Boot 4.2 (Spring Framework 7, Jackson 3, Tomcat 11) and the lecturer's own Part16 project (Boot 3.3.2). Every status code and response body shown below comes from a real run.

---

## 1. Where this fits: from Servlets/JSP to REST

In the last part, the **server built the whole page**. A servlet or JSP produced HTML, and the browser only displayed it.

```
Servlet/JSP (server-side rendering)
  Browser ──GET /add?num1=3&num2=4──► Tomcat ──► servlet builds <html>…7…</html> ──► Browser shows it

REST (data only)
  React / Android / iOS / another server ──GET /api/products/102──► Spring Boot
                                        ◄── {"id":102,"name":"Canon Camera","price":70000}
  The client decides how to show the data.
```

Why the industry moved to this:

| Problem with HTML from the server | What returning only data gives you |
|---|---|
| The Android app, the iOS app and the website each need different HTML/screens | **One backend** serves all of them, because JSON is UI-neutral |
| Frontend and backend developers edit the same JSP files | Frontend (React, Angular) and backend (Spring) are separate projects and teams |
| A page reload for every action | The frontend calls the API in the background (fetch/axios) and updates only part of the page |
| Hard for other companies to use your system | A public API (payments, maps, weather) is just URLs + JSON |

The lecturer's course does exactly this: the Spring Boot project returns JSON and a separate React project (`ecom-frontend-3-yt` in the repo) shows it.

---

## 2. What is a web service?

A **web service** is a piece of software that **another program** (not a human) calls **over the network**, usually over HTTP, with a standard data format.

- **Client**: the program that asks (browser JavaScript, mobile app, another backend, Postman, `curl`).
- **Server/provider**: the program that answers (our Spring Boot app).
- **API** (Application Programming Interface): the list of operations the service offers: which URLs, which methods, what you send, what you get back. A **web API** is an API reached over HTTP.

> Every REST API is a web service, but not every web service is REST. The two big families are **SOAP** and **REST**.

### SOAP vs REST

| | SOAP | REST |
|---|---|---|
| What it is | A **protocol** with strict rules (W3C; SOAP 1.2 in 2003) | An **architectural style** (a set of constraints), not a protocol (Roy Fielding, PhD thesis, 2000) |
| Data format | **XML only**, wrapped in an `<Envelope><Header/><Body/></Envelope>` | Any representation; in practice **JSON** (also XML, text, images) |
| Contract | **WSDL** file (XML) describes every operation; client code is generated from it | Usually **OpenAPI/Swagger** document (optional) |
| Transport | Mostly HTTP POST, but also SMTP, JMS… | HTTP, using its methods (GET, POST, PUT, PATCH, DELETE) |
| Operations | Named operations: `getProductById`, `addProduct` (verbs) | **Resources** (nouns) + HTTP methods: `GET /products/101` |
| Caching | Hard (everything is POST) | Built in: GET responses can be cached by HTTP |
| Weight | Heavy, verbose | Light, simple, fast |
| Extras | WS-Security, WS-AtomicTransaction (built-in standards) | Use HTTPS, OAuth2/JWT instead |
| Where you still see it | Banks, telecom, government, old enterprise systems | Almost all new web and mobile APIs |

The same request in both styles:

```xml
<!-- SOAP: POST /ProductService, body: -->
<soap:Envelope xmlns:soap="http://www.w3.org/2003/05/soap-envelope">
  <soap:Body>
    <getProductById><id>102</id></getProductById>
  </soap:Body>
</soap:Envelope>
```

```
REST:  GET /api/products/102        → {"id":102,"name":"Canon Camera","price":70000}
```

Other API styles you will hear about: **GraphQL** (client sends a query describing exactly which fields it wants, one endpoint), **gRPC** (binary Protocol Buffers over HTTP/2, used between microservices), **WebSocket** (two-way live connection, e.g. chat).

---

## 3. REST = REpresentational State Transfer

Break the name down:

- **Resource**: any "thing" the server knows about: a product, a user, an order, a list of products. Each one has an address, the **URI** (`/api/products/102`).
- **Representation**: the server never sends the Java object itself; it sends a **representation** of its current state in some format, e.g. JSON `{"id":102,"name":"Canon Camera","price":70000}`. The same resource could be represented as XML too.
- **State transfer**: the client and server move these representations back and forth. GET transfers the state to the client; PUT/POST transfer a new state to the server.

An API that follows the REST constraints is called **RESTful**.

### The six REST constraints (Fielding)

| # | Constraint | Meaning | In our Spring app |
|---|---|---|---|
| 1 | **Client–server** | UI and data storage are separate and evolve independently | React frontend + Spring Boot backend |
| 2 | **Stateless** | Every request carries **everything** needed to understand it; the server keeps **no client session** between requests | No `HttpSession`; login info is sent with each request (e.g. a JWT in the `Authorization` header, covered in the security part) |
| 3 | **Cacheable** | Responses say whether they can be cached | `Cache-Control`, `ETag` headers; GET can be cached |
| 4 | **Uniform interface** | Same rules for every resource: resources identified by URIs, manipulated through representations, self-descriptive messages (`Content-Type`), hypermedia (links) | `/api/products/{id}` + GET/POST/PUT/DELETE + JSON |
| 5 | **Layered system** | The client cannot tell if it talks to the real server or to a proxy, load balancer, cache, API gateway | Nginx / cloud load balancer in front of Spring Boot |
| 6 | **Code on demand** (optional) | Server may send code to run on the client | JavaScript sent to the browser |

Statelessness is what lets you run 10 copies of the same Spring Boot app behind a load balancer: any copy can answer any request because none of them remembers the client.

---

## 4. Resources and URI design

A REST URL names a **thing (noun)**; the **HTTP method is the verb**.

| Bad (verbs in URL, RPC style) | Good (REST style) |
|---|---|
| `GET /getAllProducts` | `GET /api/products` |
| `GET /getProduct?id=102` | `GET /api/products/102` |
| `POST /addProduct` | `POST /api/products` |
| `POST /updateProduct` | `PUT /api/products/102` |
| `GET /deleteProduct/102` | `DELETE /api/products/102` |

Rules of thumb:

1. **Plural nouns** for collections: `/products`, `/users`, `/orders`.
2. **ID in the path** for one item: `/products/102`.
3. **Nesting** for relations: `/users/7/orders` (orders of user 7), `/users/7/orders/3`.
4. **Query parameters** for filtering, sorting, paging, searching: `/products?maxPrice=50000&sort=price&page=2&size=20`, `/products/search?keyword=mic` (the lecturer's Part28 search feature).
5. Lowercase, words separated with **hyphens**: `/product-categories`, not `/productCategories`.
6. No file extensions (`.json`): the format is chosen with headers (section 7).
7. A common prefix like `/api` (and maybe a version, `/api/v1`) separates the API from web pages.

**URI vs URL**: a URI identifies a resource; a URL is a URI that also tells you where/how to reach it (`http://localhost:8080/api/products/102`). In everyday REST talk people use them interchangeably.

Parts of a URL (repeat from the Servlets part):

```
http://localhost:8080/api/products/102?fields=name#top
└┬─┘   └───┬───┘ └┬─┘└───────┬───────┘└────┬────┘└┬┘
scheme    host   port      path          query  fragment (never sent to server)
```

---

## 5. HTTP methods and CRUD

**CRUD** = the four things you do with stored data: **C**reate, **R**ead, **U**pdate, **D**elete. REST maps them to HTTP methods:

| CRUD | HTTP method | URL | Request body | Typical success response |
|---|---|---|---|---|
| Create | **POST** | `/api/products` (the collection) | New product JSON (no id) | **201 Created** + `Location: /api/products/104` + created product |
| Read all | **GET** | `/api/products` | none | **200 OK** + JSON array |
| Read one | **GET** | `/api/products/102` | none | **200 OK** + product, or **404** |
| Update (whole) | **PUT** | `/api/products/102` | Full product JSON | **200 OK** + updated product (or **204**), **404** if missing |
| Update (part) | **PATCH** | `/api/products/102` | Only changed fields, e.g. `{"price":45000}` | **200 OK** + updated product |
| Delete | **DELETE** | `/api/products/102` | none | **204 No Content** (or 200), **404** if missing |

Other methods: **HEAD** (= GET without body, to check headers/existence), **OPTIONS** (which methods are allowed; browsers send it as the CORS "preflight", section 20), TRACE, CONNECT.

SQL comparison (you know this from JDBC):

| HTTP | SQL |
|---|---|
| POST | `INSERT` |
| GET | `SELECT` |
| PUT / PATCH | `UPDATE` |
| DELETE | `DELETE` |

### Safe and idempotent

- **Safe**: does not change anything on the server (read-only). GET, HEAD, OPTIONS.
- **Idempotent**: doing it **once or ten times leaves the server in the same state**. Important because networks retry requests.

| Method | Safe | Idempotent | Why |
|---|---|---|---|
| GET | ✔ | ✔ | Only reads |
| PUT | ✘ | ✔ | "Set product 101 to X": sending it twice still leaves X |
| DELETE | ✘ | ✔ | After the first call it is gone; the second changes nothing (it may answer 404, but the **state** is the same) |
| POST | ✘ | ✘ | Each call creates a **new** item |
| PATCH | ✘ | not guaranteed | `{"price":45000}` is idempotent; `{"op":"add-10-percent"}` is not |

Real run against the corrected app (section 14):

```
PUT /api/products/101 {"name":"Same","price":1}  twice  →  {"id":101,"name":"Same","price":1}  both times (state same)
POST /api/products   {"name":"Dup","price":1}    twice  →  {"id":105,...} then {"id":106,...}  (two new products)
```

C++/CP analogy: idempotent is like `a[i] = x` (repeat it, same result); not idempotent is like `v.push_back(x)` (each call grows the vector).

---

## 6. HTTP status codes

The first line of every HTTP response carries a 3-digit code. Classes:

| Range | Meaning |
|---|---|
| 1xx | Informational (rare) |
| **2xx** | **Success** |
| 3xx | Redirection |
| **4xx** | **Client made a mistake** |
| **5xx** | **Server failed** |

The codes a REST API actually uses (Spring's `HttpStatus` enum has all of them):

| Code | `HttpStatus` | When | Seen in our tests |
|---|---|---|---|
| 200 OK | `OK` | Successful GET/PUT/PATCH with a body | GET list, GET one, PUT, PATCH |
| 201 Created | `CREATED` | POST created something; add a `Location` header | POST on the corrected app |
| 204 No Content | `NO_CONTENT` | Success, nothing to send (DELETE) | DELETE |
| 301 / 302 / 304 | `MOVED_PERMANENTLY` / `FOUND` / `NOT_MODIFIED` | Moved; 304 = "your cached copy is still good" | |
| 400 Bad Request | `BAD_REQUEST` | Broken JSON, failed validation, `/products/abc` for an int id | ✔ |
| 401 Unauthorized | `UNAUTHORIZED` | Not logged in / no valid token | (security part) |
| 403 Forbidden | `FORBIDDEN` | Logged in but not allowed | (security part) |
| 404 Not Found | `NOT_FOUND` | No such resource / URL | `/products/999` on the corrected app |
| 405 Method Not Allowed | `METHOD_NOT_ALLOWED` | URL exists but not for this method (`DELETE /products`) | ✔ |
| 406 Not Acceptable | `NOT_ACCEPTABLE` | Client's `Accept` format cannot be produced (`Accept: application/xml`) | ✔ |
| 409 Conflict | `CONFLICT` | Duplicate, version conflict | |
| 415 Unsupported Media Type | `UNSUPPORTED_MEDIA_TYPE` | Body format not supported (form data sent to a JSON endpoint) | ✔ |
| 422 Unprocessable Content | `UNPROCESSABLE_CONTENT` | Valid JSON but breaks business rules (some APIs use it instead of 400) | |
| 429 Too Many Requests | `TOO_MANY_REQUESTS` | Rate limit | |
| 500 Internal Server Error | `INTERNAL_SERVER_ERROR` | Uncaught exception in your code | |
| 503 Service Unavailable | `SERVICE_UNAVAILABLE` | Server down/overloaded | |

Easy memory trick: **4xx = "you" (client) messed up, 5xx = "we" (server) messed up.**

---

## 7. Representations: JSON, XML and the headers that choose them

### JSON (JavaScript Object Notation, RFC 8259)

```json
{
  "id": 102,
  "name": "Canon Camera",
  "price": 70000,
  "inStock": true,
  "tags": ["camera", "dslr"],
  "brand": { "name": "Canon", "country": "Japan" },
  "discount": null
}
```

- Types: **object** `{}`, **array** `[]`, **string** `"..."` (double quotes only), **number**, **true/false**, **null**.
- Keys are always strings in double quotes. No comments, no trailing commas.
- Compared to XML: shorter, maps directly to objects and arrays in every language, native in JavaScript.

Same product in XML:

```xml
<product><id>102</id><name>Canon Camera</name><price>70000</price></product>
```

Java ↔ JSON mapping that Jackson uses:

| Java | JSON |
|---|---|
| object/record with getters or record components | `{ ... }` |
| `List`, array, `Set` | `[ ... ]` |
| `Map<String, X>` | `{ "key": ... }` |
| `String`, `char` | `"..."` |
| `int`, `long`, `double`, `BigDecimal` | number |
| `boolean` | `true` / `false` |
| `null` | `null` |
| `LocalDate` | `"2026-12-18"` (ISO) or custom with `@JsonFormat(pattern = "dd-MM-yyyy")` (lecturer's Part24 entity) |

### Headers that control the format

| Header | Sent by | Meaning | Example |
|---|---|---|---|
| `Content-Type` | whoever sends a **body** | "The body I am sending is in this format" | `Content-Type: application/json` |
| `Accept` | client | "I want the answer in this format" | `Accept: application/json` |
| `Location` | server | URL of the newly created resource (with 201) | `Location: http://localhost:8098/api/products/104` |
| `Authorization` | client | credentials/token | `Authorization: Bearer eyJ...` |
| `Allow` | server | methods allowed on a URL (in 405 and OPTIONS answers) | `Allow: GET,HEAD,POST,OPTIONS` |

Media types (MIME types) you will see: `application/json`, `application/xml`, `text/plain`, `text/html`, `application/x-www-form-urlencoded` (HTML form), `multipart/form-data` (file upload: lecturer's Part25 product image), `application/problem+json` (error details, section 17), `image/png`.

**Content negotiation**: the server picks the representation that matches the client's `Accept`. Spring Boot, out of the box, only has a JSON converter (Jackson), so:

```
GET /api/products/101   Accept: application/xml
→ 406 {"detail":"Acceptable representations: [application/json, application/*+json].","status":406,"title":"Not Acceptable"}
```

Adding the Jackson XML module to the pom (`tools.jackson.dataformat:jackson-dataformat-xml` for Boot 4/Jackson 3, `com.fasterxml.jackson.dataformat:jackson-dataformat-xml` for Boot 3) registers an XML converter, and the same endpoint can then answer with XML when the client asks for it. You can also restrict an endpoint: `@GetMapping(value = "/products", produces = "application/json")`, and `@PostMapping(consumes = "application/json")`.

---

## 8. Jackson: how Java objects become JSON

Spring itself does not convert objects to JSON. It uses **HttpMessageConverters**; for JSON the converter uses the **Jackson** library, which `spring-boot-starter-webmvc` (Boot 4) / `spring-boot-starter-web` (Boot 3) pulls in automatically.

- **Serialization**: Java object → JSON text (when you **return** an object from a `@RestController` method).
- **Deserialization**: JSON text → Java object (when a method parameter has **`@RequestBody`**).

```
Request body {"name":"Laptop","price":90000}
      │  Jackson (deserialize)   ← chosen because Content-Type: application/json
      ▼
Product product   →  your method  →  returns Product saved
                                         │  Jackson (serialize)  ← chosen because Accept allows JSON
                                         ▼
                              {"id":104,"name":"Laptop","price":90000}
```

How Jackson finds the fields:

- **Normal class** (lecturer's `Product` with Lombok `@Data`): uses the **getters** to write JSON (`getProdName()` → `"prodName"`), and for reading it calls the **no-arg constructor** and then the **setters**. That is why the lecturer's class needs `@NoArgsConstructor` (Lombok) as well as `@AllArgsConstructor`.
- **Record** (Java 16+, our corrected app): uses the record components and the canonical constructor. No getters/setters/Lombok needed.

Using Jackson directly (no Spring), to see what Spring does for you:

```java
// Boot 4 / Jackson 3: package tools.jackson.databind
// Boot 3 / Jackson 2: package com.fasterxml.jackson.databind
ObjectMapper mapper = new ObjectMapper();            // Jackson 3 also offers JsonMapper.builder().build()
String json = mapper.writeValueAsString(new Product(1, "Pen", 10));   // {"id":1,"name":"Pen","price":10}
Product p   = mapper.readValue(json, Product.class);
```

Checked against the Boot 4.2.1 jar: it ships `jackson-databind-3.1.9` (package `tools.jackson.databind`) but still `jackson-annotations-2.21`, so the **annotations keep their old package** `com.fasterxml.jackson.annotation` in Jackson 3. Old `@JsonFormat`/`@JsonIgnore` imports keep working.

Useful Jackson annotations: `@JsonProperty("product_name")` (rename a field in JSON), `@JsonIgnore` (leave a field out, e.g. a password), `@JsonFormat(pattern="dd-MM-yyyy")` (dates), `@JsonInclude(Include.NON_NULL)` (skip null fields).

### Jackson 3 gotcha found while testing (Spring Boot 4)

Spring Boot 4 uses **Jackson 3**, which changed a default: `DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES` is now **on**. With `record Product(int id, ...)`, a POST without `"id"` failed:

```
POST {"name":"Laptop","price":90000}
→ 400 Bad Request
log: JSON parse error: Cannot map `null` into type `int`
     (set `DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES` to 'false' to allow)
```

Fix used: make fields that may be missing **wrapper types** (`Integer id`), or use a separate request class without the id. A missing primitive field the client **must** send (`price`) now gives 400 by itself, which is useful. In Boot 3 / Jackson 2 the missing `int` silently became `0`. That is why the lecturer's POST without a price would have stored price 0.

---

## 9. Creating a Spring Boot REST project

**start.spring.io** (Spring Initializr, seen in the Maven part): Project **Maven**, Language **Java**, Spring Boot (latest stable), Group `com.telusko`, Artifact `shop`, Packaging **Jar**, Java **25** (or 21/17, whatever JDK you have), dependencies **Spring Web** (+ **Validation**, + **Lombok** if you want it). Generate → unzip → open the folder in VS Code / IntelliJ.

The same from the terminal:

```bash
# Linux / macOS
curl https://start.spring.io/starter.zip -d type=maven-project -d javaVersion=25 \
     -d groupId=com.telusko -d artifactId=shop -d dependencies=web,validation -o shop.zip
unzip shop.zip -d shop && cd shop
```

```bat
:: Command Prompt (curl.exe and tar.exe ship with Windows 10/11)
curl https://start.spring.io/starter.zip -d type=maven-project -d javaVersion=25 -d groupId=com.telusko -d artifactId=shop -d dependencies=web,validation -o shop.zip
mkdir shop && tar -xf shop.zip -C shop && cd shop
```

```powershell
# PowerShell: write curl.exe (plain "curl" is an alias for Invoke-WebRequest in PowerShell 5.1)
curl.exe https://start.spring.io/starter.zip -d type=maven-project -d javaVersion=25 -d groupId=com.telusko -d artifactId=shop -d dependencies=web,validation -o shop.zip
Expand-Archive shop.zip -DestinationPath shop; cd shop
```

What `Spring Web` gives you: `spring-boot-starter-webmvc` (Boot 4; named `spring-boot-starter-web` in Boot 3): **Spring MVC** + **embedded Tomcat** + **Jackson**. No Tomcat install, no `web.xml`, no WAR deployment like in the Servlets part: the app is a normal JAR with its own server inside.

Run it:

| | Linux / macOS | Command Prompt | PowerShell |
|---|---|---|---|
| Run with the wrapper | `./mvnw spring-boot:run` | `mvnw spring-boot:run` | `.\mvnw spring-boot:run` |
| Build the JAR | `./mvnw clean package` | `mvnw clean package` | `.\mvnw clean package` |
| Run the JAR | `java -jar target/shop-0.0.1-SNAPSHOT.jar` | `java -jar target\shop-0.0.1-SNAPSHOT.jar` | `java -jar target\shop-0.0.1-SNAPSHOT.jar` |
| Other port, one time | `java -jar target/shop-0.0.1-SNAPSHOT.jar --server.port=9090` | same with `\` | same with `\` |

Permanent port: `server.port=8098` in `src/main/resources/application.properties` (default **8080**). Startup log line to look for: `Tomcat started on port 8098 (http)` and `Started ShopApplication in 1.95 seconds`. Stop with **Ctrl+C**.

Port already used? `Web server failed to start. Port 8080 was already in use.` Find who uses it: Linux `lsof -i :8080`, cmd/PowerShell `netstat -ano | findstr :8080` then `taskkill /PID <pid> /F`.

Project layers (lecturer's Part14 "Spring MVC and Layers"):

```
Client ──HTTP──► Controller  (@RestController: URLs, HTTP in/out, status codes)
                     │
                     ▼
                 Service     (@Service: business rules)
                     │
                     ▼
                 Repository  (@Repository: database; in the next part, Spring Data JPA)
                     │
                     ▼
                  Database
Model / entity (Product) travels between the layers.
```

The lecturer keeps the data in an `ArrayList` in the service for now; the next part (ORM/JPA, Part18+) replaces it with a database.

---

## 10. Spring annotations for REST

| Annotation | Since | Put on | Does |
|---|---|---|---|
| `@Controller` | Spring 2.5 | class | MVC controller; return value is a **view name** (JSP/Thymeleaf) |
| `@ResponseBody` | Spring 3.0 | method/class | Write the return value **into the response body** (via Jackson), don't look for a view |
| `@RestController` | Spring 4.0 | class | `@Controller` + `@ResponseBody` on every method |
| `@RequestMapping` | Spring 2.5 | class/method | Map a URL (any method unless `method=` is given) |
| `@GetMapping` `@PostMapping` `@PutMapping` `@DeleteMapping` `@PatchMapping` | Spring 4.3 | method | Shortcut for `@RequestMapping(method = RequestMethod.GET)` etc. |
| `@PathVariable` | Spring 3.0 | parameter | Value from the URL path: `/products/{id}` |
| `@RequestParam` | Spring 2.5 | parameter | Value from the query string / form: `?maxPrice=500` |
| `@RequestBody` | Spring 3.0 | parameter | Deserialize the request body (JSON) into the object |
| `@RequestHeader` | Spring 3.0 | parameter | Read a header: `@RequestHeader("Authorization") String auth` |
| `@ResponseStatus` | Spring 3.0 | method/exception class | Fixed status, e.g. `@ResponseStatus(HttpStatus.CREATED)` |
| `ResponseEntity<T>` | Spring 3.0 | return type | Full control: status + headers + body |
| `@ExceptionHandler` | Spring 3.0 | method | Turn an exception into a response |
| `@ControllerAdvice` / `@RestControllerAdvice` | 3.2 / 4.3 | class | Exception handlers for **all** controllers |
| `@CrossOrigin` | Spring 4.2 | class/method | Allow browser calls from other origins (CORS) |
| `@Valid` | Jakarta Validation | parameter | Run the `@NotBlank`, `@Min`… checks on the body |

### `@Controller` vs `@RestController`

```java
@Controller                         // Servlet/JSP style: returns the NAME of a page
public class PageController {
    @RequestMapping("/")
    public String home() { return "index"; }          // → looks for index.jsp / index.html
}

@Controller                         // long form of REST
public class LongFormController {
    @RequestMapping("/hello")
    @ResponseBody                   // "the String IS the response"
    public String hello() { return "Hi"; }            // → body: Hi
}

@RestController                     // short form: @ResponseBody is applied to all methods
public class HomeController {       // (lecturer's code)
    @RequestMapping("/")
    public String greet() { return "Hi, Welcome to Telusko!!!"; }
    @RequestMapping("/about")
    public String about() { return "We don't teach, we Educate!!"; }
}
```

Real result: `GET /` → `200`, `Content-Type: text/plain;charset=UTF-8`, body `Hi, Welcome to Telusko!!!`. A `String` goes out as text; an object or list goes out as JSON.

### From `@RequestMapping` to `@GetMapping` (long form → short form)

```java
@RequestMapping(value = "/products", method = RequestMethod.GET)   // long form
@GetMapping("/products")                                            // same thing (Spring 4.3+)
```

A plain `@RequestMapping("/login")` accepts **every** method: we sent `POST /login` to the lecturer's `LoginController` and got `200`. Use the specific `@XxxMapping` so that wrong methods get **405**.

### Class-level prefix

```java
@RestController
@RequestMapping("/api")              // every method below starts with /api
public class ProductController {
    @GetMapping("/products")         // → GET /api/products
    ...
}
```

### `@PathVariable` vs `@RequestParam`

```java
@GetMapping("/products/{prodId}")
public Product getProductById(@PathVariable int prodId)   // /products/102 → prodId = 102
// If the names differ: @PathVariable("prodId") int id

@GetMapping("/products")
public List<Product> getAll(@RequestParam(required = false) Integer maxPrice)   // /products?maxPrice=50000
// @RequestParam(defaultValue = "0") int page
```

| | Path variable | Query parameter |
|---|---|---|
| Looks like | `/products/102` | `/products?maxPrice=50000` |
| Use for | **Which** resource (identity) | **How** to filter/sort/page a collection |
| Optional? | No (it is part of the path) | Usually optional |
| Wrong type | `/products/abc` → **400** (`Failed to convert 'id' with value: 'abc'`) | `?maxPrice=x` → 400 |

---

## 11. The lecturer's code (spring6yt Part15 and Part16)

`model/Product.java` (Lombok generates getters, setters, constructors, `toString`, `equals`, `hashCode`):

```java
@Data
@AllArgsConstructor
@NoArgsConstructor
@Component
public class Product {
    private int prodId;
    private String prodName;
    private int price;
}
```

Without Lombok the same class would need a no-arg constructor, an all-args constructor, 3 getters, 3 setters, `toString`… (that is what `@Data` + the constructor annotations write for you at compile time). `@Component` is not needed on a model class: Spring does not have to manage `Product` objects; Jackson creates them.

`service/ProductService.java`:

```java
@Service
public class ProductService {

    List<Product> products = new ArrayList<>(Arrays.asList(
            new Product(101, "Iphone", 50000),
            new Product(102, "Canon Camera", 70000),
            new Product(103, "Shure Mic", 10000)));

    public List<Product> getProducts() { return products; }

    public Product getProductById(int prodId) {
        return products.stream()
                .filter(p -> p.getProdId() == prodId)
                .findFirst()
                .orElse(new Product(100, "No Item", 0));
    }

    public void addProduct(Product prod) { products.add(prod); }

    public void updateProduct(Product prod) {
        int index = 0;
        for (int i = 0; i < products.size(); i++)
            if (products.get(i).getProdId() == prod.getProdId())
                index = i;
        products.set(index, prod);
    }

    public void deleteProduct(int prodId) {
        int index = 0;
        for (int i = 0; i < products.size(); i++)
            if (products.get(i).getProdId() == prodId)
                index = i;
        products.remove(index);
    }
}
```

Why `new ArrayList<>(Arrays.asList(...))` and not just `Arrays.asList(...)` or `List.of(...)`: `Arrays.asList` is fixed-size (`add` → `UnsupportedOperationException`) and `List.of` (Java 9) is fully immutable. Wrapping in `new ArrayList<>` gives a list you can add to and remove from.

`controller/ProductController.java`:

```java
@RestController
public class ProductController {

    @Autowired
    ProductService service;

    @GetMapping("/products")
    public List<Product> getProducts() { return service.getProducts(); }

    @GetMapping("/products/{prodId}")
    public Product getProductById(@PathVariable int prodId) { return service.getProductById(prodId); }

    @PostMapping("/products")
    public void addProduct(@RequestBody Product prod) { service.addProduct(prod); }

    @PutMapping("/products")
    public void updateProduct(@RequestBody Product prod) { service.updateProduct(prod); }

    @DeleteMapping("/products/{prodId}")
    public void deleteProduct(@PathVariable int prodId) { service.deleteProduct(prodId); }
}
```

Flow of `POST /products` with body `{"prodId":104,"prodName":"Laptop","price":90000}`:

1. Tomcat receives the request, hands it to Spring's `DispatcherServlet` (the one servlet that Spring registers, the front controller).
2. DispatcherServlet finds the method mapped to `POST /products` → `addProduct`.
3. `@RequestBody` + `Content-Type: application/json` → Jackson calls `new Product()` and `setProdId(104)`, `setProdName("Laptop")`, `setPrice(90000)`.
4. The method runs; it returns `void`, so the response is `200` with an empty body.

### Part24: the same API, a bit more professional

```java
@RestController
@RequestMapping("/api")
@CrossOrigin
public class ProductController {

    @Autowired
    private ProductService service;

    @GetMapping("/products")
    public ResponseEntity<List<Product>> getAllProducts() {
        return new ResponseEntity<>(service.getAllProducts(), HttpStatus.OK);
    }

    @GetMapping("/product/{id}")
    public ResponseEntity<Product> getProduct(@PathVariable int id) {
        Product product = service.getProduct(id);
        if (product != null)
            return new ResponseEntity<>(product, HttpStatus.OK);
        else
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
    }
}
```

`ResponseEntity` lets the method choose the status: 404 for a missing product instead of a fake "No Item".

---

## 12. Testing an API: browser, Postman, curl, PowerShell

A browser address bar can only send **GET**. For POST/PUT/DELETE you need a client:

- **Postman** (the lecturer's tool): pick the method, type the URL, **Body → raw → JSON**, paste JSON, **Send**. Postman sets `Content-Type: application/json` when you choose JSON. You see the status, time, headers and body. Collections save requests; environments hold variables like `{{baseUrl}}`.
- Alternatives: Insomnia, Bruno, Thunder Client / REST Client extensions in VS Code, IntelliJ HTTP Client (`.http` files).
- **curl**, from any terminal:

```bash
# Linux / macOS (bash)
B=http://localhost:8098/api/products
curl $B                                         # GET list
curl "$B?maxPrice=50000"                        # GET with query parameter (quote because of ? and &)
curl -i $B/102                                  # -i: show status line and headers too
curl -X POST $B -H "Content-Type: application/json" -d '{"name":"Laptop","price":90000}'
curl -X PUT  $B/103 -H "Content-Type: application/json" -d '{"name":"Shure SM7B","price":35000}'
curl -X PATCH $B/101 -H "Content-Type: application/json" -d '{"price":45000}'
curl -X DELETE -i $B/102
curl -I $B/101                                  # HEAD request
curl -X OPTIONS -i $B                           # see the Allow header
```

```bat
:: Command Prompt: single quotes do not work; use double quotes and escape inner ones with \"
set B=http://localhost:8098/api/products
curl %B%
curl -X POST %B% -H "Content-Type: application/json" -d "{\"name\":\"Laptop\",\"price\":90000}"
curl -X DELETE -i %B%/102
```

```powershell
# PowerShell 5.1 (Windows 11 default)
$B = "http://localhost:8098/api/products"
Invoke-RestMethod $B | Format-Table                           # GET; JSON becomes PowerShell objects

$body = @{ name = "Keyboard"; price = 2500 } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri $B -ContentType "application/json" -Body $body
Invoke-RestMethod -Method Put -Uri "$B/103" -ContentType "application/json" -Body '{"name":"Shure SM7B","price":35000}'
Invoke-RestMethod -Method Delete -Uri "$B/105"

# Error statuses throw an exception in PowerShell 5.1; read the code like this:
try { Invoke-WebRequest "$B/999" -UseBasicParsing } catch { $_.Exception.Response.StatusCode.value__ }   # 404
# (PowerShell 7+ has -SkipHttpErrorCheck instead; 5.1 does not: "A parameter cannot be found...")

# Real curl in PowerShell: write curl.exe, and escape inner quotes with \"
curl.exe -s -X POST $B -H "Content-Type: application/json" -d '{\"name\":\"Mouse\",\"price\":700}'
```

All of these were run against the corrected app; e.g. the PowerShell POST printed `id 107 name Keyboard price 2500`, and `curl.exe -i $B/999` showed `HTTP/1.1 404` with `Content-Type: application/problem+json`.

---

## 13. What happened when I ran the lecturer's Part16 code

Real results (port 8097, starting list 101, 102, 103):

| Request | Got | Should be | Problem |
|---|---|---|---|
| `GET /products/999` | **200** `{"prodId":100,"prodName":"No Item","price":0}` | **404** | A fake object hides "not found" from the client |
| `POST /products` (valid JSON) | **200**, empty body | **201** + `Location` + created item | Client doesn't learn what was created |
| `PUT /products` with `{"prodId":555,...}` (no such id) | **replaced Iphone (101)** with the new product | **404** | `index` starts at `0`, so "not found" means "index 0" |
| `DELETE /products/999` | **deleted the first product** | **404** | Same `index = 0` bug |
| POST form data (`name=x`) | 415 | 415 ✔ | Spring handles it |
| POST broken JSON | 400 | 400 ✔ | |
| `GET /products/abc` | 400 | 400 ✔ | |
| `PATCH /products` | 405 | 405 ✔ | No PATCH mapping |
| `Accept: application/xml` | 406 | 406 ✔ | Only JSON available |
| `POST /login` | 200 | 405 | `@RequestMapping` without `method` accepts any method |
| client sends `prodId` itself | stored as sent | server should assign ids | Two clients can send the same id |

Fix for the index bug in the lecturer's style (start with "not found" and check it):

```java
public void deleteProduct(int prodId) {
    int index = -1;
    for (int i = 0; i < products.size(); i++)
        if (products.get(i).getProdId() == prodId) { index = i; break; }
    if (index == -1) throw new ProductNotFoundException(prodId);
    products.remove(index);
}
// or simply: if (!products.removeIf(p -> p.getProdId() == prodId)) throw new ProductNotFoundException(prodId);
```

These bugs are not a problem later in the course because the ArrayList is replaced by a database (JPA `save`, `deleteById`), but the **status code** lessons stay.

Also note the Spring default error body (before we add our own handler):

```json
{"timestamp":"2026-12-18T08:55:41.949Z","status":415,"error":"Unsupported Media Type","path":"/products"}
```

---

## 14. Corrected CRUD API (Spring Boot 4.2, Java 25), complete and tested

```
shop/src/main/java/com/telusko/shop/
├── ShopApplication.java            (generated: @SpringBootApplication + main)
├── Product.java                    record + validation
├── ProductNotFoundException.java
├── ProductService.java             in-memory store
├── ProductController.java          REST endpoints
└── ApiErrors.java                  error handling (section 17)
```

`Product.java`:

```java
package com.telusko.shop;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record Product(Integer id, @NotBlank String name, @Min(0) int price) { }
```

`ProductNotFoundException.java`:

```java
public class ProductNotFoundException extends RuntimeException {
    public ProductNotFoundException(int id) {
        super("Product " + id + " not found");
    }
}
```

`ProductService.java`:

```java
@Service
public class ProductService {
    private final Map<Integer, Product> products = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(104);

    public ProductService() {
        products.put(101, new Product(101, "Iphone", 50000));
        products.put(102, new Product(102, "Canon Camera", 70000));
        products.put(103, new Product(103, "Shure Mic", 10000));
    }

    public List<Product> findAll(Integer maxPrice) {
        return products.values().stream()
                .filter(p -> maxPrice == null || p.price() <= maxPrice)
                .sorted(Comparator.comparingInt(Product::id))
                .toList();
    }

    public Product findById(int id) {
        Product p = products.get(id);
        if (p == null) throw new ProductNotFoundException(id);
        return p;
    }

    public Product create(Product p) {
        int id = nextId.getAndIncrement();               // the SERVER chooses the id
        Product saved = new Product(id, p.name(), p.price());
        products.put(id, saved);
        return saved;
    }

    public Product update(int id, Product p) {
        if (!products.containsKey(id)) throw new ProductNotFoundException(id);
        Product updated = new Product(id, p.name(), p.price());   // id from the URL wins
        products.put(id, updated);
        return updated;
    }

    public Product changePrice(int id, int price) {
        Product old = findById(id);
        Product updated = new Product(id, old.name(), price);
        products.put(id, updated);
        return updated;
    }

    public void delete(int id) {
        if (products.remove(id) == null) throw new ProductNotFoundException(id);
    }
}
```

Why `ConcurrentHashMap` and `AtomicInteger`: Tomcat serves requests on **many threads at once** (log shows `nio-8098-exec-1`, `exec-2`…), and the service is a **singleton** shared by all of them. A plain `ArrayList`/`HashMap`/`int counter` can be corrupted by two simultaneous requests (Core Java multithreading part). A map also gives O(1) lookup by id instead of the O(n) loop. (C++: like `unordered_map<int, Product>` + `std::atomic<int>`.)

`ProductController.java`:

```java
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {   // constructor injection: no @Autowired needed
        this.service = service;
    }

    @GetMapping
    public List<Product> getAll(@RequestParam(required = false) Integer maxPrice) {
        return service.findAll(maxPrice);
    }

    @GetMapping("/{id}")
    public Product getOne(@PathVariable int id) {
        return service.findById(id);
    }

    @PostMapping
    public ResponseEntity<Product> create(@Valid @RequestBody Product product) {
        Product saved = service.create(product);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(saved.id()).toUri();
        return ResponseEntity.created(location).body(saved);
    }

    @PutMapping("/{id}")
    public Product update(@PathVariable int id, @Valid @RequestBody Product product) {
        return service.update(id, product);
    }

    @PatchMapping("/{id}")
    public Product changePrice(@PathVariable int id, @RequestBody Map<String, Integer> body) {
        return service.changePrice(id, body.get("price"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable int id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
```

Constructor injection vs the lecturer's field injection (`@Autowired ProductService service;`): both work. Constructor injection lets the field be `final`, makes the dependency obvious, and lets you write `new ProductController(fakeService)` in a JUnit test without Spring.

Real test run:

```
GET    /api/products                     200 [{"id":101,"name":"Iphone","price":50000},{"id":102,...},{"id":103,...}]
GET    /api/products?maxPrice=50000      200 [{"id":101,...,"price":50000},{"id":103,"name":"Shure Mic","price":10000}]
GET    /api/products/102                 200 {"id":102,"name":"Canon Camera","price":70000}
GET    /api/products/999                 404 {"detail":"Product 999 not found","status":404,"title":"Not Found"}
POST   {"name":"Laptop","price":90000}   201 Location: http://localhost:8098/api/products/104
                                             {"id":104,"name":"Laptop","price":90000}
PUT    /103 {"name":"Shure SM7B",...}    200 {"id":103,"name":"Shure SM7B","price":35000}
PUT    /555                              404 {"detail":"Product 555 not found",...}
PATCH  /101 {"price":45000}              200 {"id":101,"name":"Iphone","price":45000}
DELETE /102                              204 (no body)
DELETE /102 again                        404 {"detail":"Product 102 not found",...}
POST   {"name":"","price":-5}            400 {"detail":"Invalid product","status":400,"title":"Bad Request",
                                              "name":"must not be blank","price":"must be greater than or equal to 0"}
POST   {"price":5}                       400 {... "name":"must not be blank"}
POST   {"name":"NoPrice"}                400 {"detail":"Failed to read request",...}   (missing int, Jackson 3)
POST   {bad                              400 {"detail":"Failed to read request",...}
POST   form data name=x                  415 {"detail":"Content-Type 'application/x-www-form-urlencoded;charset=UTF-8' is not supported.",...}
GET    /api/products/abc                 400 {"detail":"Failed to convert 'id' with value: 'abc'",...}
DELETE /api/products                     405 {"detail":"Method 'DELETE' is not supported.",...}
GET    /101  Accept: application/xml     406 {"detail":"Acceptable representations: [application/json, application/*+json].",...}
OPTIONS /api/products                    Allow: GET,HEAD,POST,OPTIONS
```

---

## 15. `ResponseEntity`: choosing status, headers and body

Long form → short form (both build the same response):

```java
// 1. Constructor (lecturer's Part24 style)
return new ResponseEntity<>(product, HttpStatus.OK);
return new ResponseEntity<>(HttpStatus.NOT_FOUND);

// 2. Static builder methods
return ResponseEntity.ok(product);                       // 200 + body
return ResponseEntity.status(HttpStatus.CREATED).body(saved);
return ResponseEntity.created(location).body(saved);     // 201 + Location header + body
return ResponseEntity.noContent().build();               // 204
return ResponseEntity.notFound().build();                // 404, no body
return ResponseEntity.badRequest().body(error);          // 400
return ResponseEntity.ok().header("X-Total-Count", "3").body(list);

// 3. Optional (Spring 5.1+): 200 with body, or 404
return ResponseEntity.of(optionalProduct);

// 4. No ResponseEntity at all: return the object (200) and throw exceptions for errors
//    (our corrected app) or fix the status with @ResponseStatus(HttpStatus.CREATED)
```

| Pick | When |
|---|---|
| Return the object | Normal 200 responses; errors come from exceptions + a global handler |
| `ResponseEntity` | Non-200 success codes (201, 204), extra headers, status decided at runtime |

---

## 16. Validation (`spring-boot-starter-validation`)

Hibernate Validator implements the **Jakarta Bean Validation** spec. Put constraints on the fields/record components and `@Valid` before `@RequestBody`:

```java
public record Product(Integer id, @NotBlank String name, @Min(0) int price) { }

@PostMapping
public ResponseEntity<Product> create(@Valid @RequestBody Product product) { ... }
```

Common constraints (package `jakarta.validation.constraints`):

| Annotation | Checks |
|---|---|
| `@NotNull` | not null |
| `@NotEmpty` | not null and size > 0 (String, collection) |
| `@NotBlank` | not null and has a non-space character (String) |
| `@Size(min=2, max=50)` | length / collection size |
| `@Min(0)` `@Max(100)` | number range |
| `@Positive` `@PositiveOrZero` `@Negative` | sign |
| `@Email` | e-mail format |
| `@Pattern(regexp="[A-Z]{3}\\d{3}")` | regex |
| `@Past` `@Future` | dates |

Custom message: `@NotBlank(message = "name is required")`. If validation fails, Spring throws `MethodArgumentNotValidException` → 400. Always validate on the server: the frontend's checks can be skipped by anyone using curl or Postman.

---

## 17. Error handling: `@ExceptionHandler`, `@RestControllerAdvice`, `ProblemDetail`

Path from local to global:

```java
// 1. Inside one controller: handles exceptions from this controller only
@ExceptionHandler(ProductNotFoundException.class)
public ResponseEntity<String> notFound(ProductNotFoundException e) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
}

// 2. On the exception class itself
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ProductNotFoundException extends RuntimeException { ... }

// 3. Global, for all controllers (best): @RestControllerAdvice = @ControllerAdvice + @ResponseBody
```

**`ProblemDetail`** (Spring 6.0+) is the standard error format from **RFC 9457 "Problem Details for HTTP APIs"** (2023, replaced RFC 7807 from 2016). Fields: `type`, `title`, `status`, `detail`, `instance`, plus any extra properties. Content type: `application/problem+json`.

The tested `ApiErrors.java`:

```java
@RestControllerAdvice
public class ApiErrors extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ProductNotFoundException.class)
    public ProblemDetail notFound(ProductNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid product");
        e.getBindingResult().getFieldErrors()
                .forEach(f -> pd.setProperty(f.getField(), f.getDefaultMessage()));
        return ResponseEntity.badRequest().body(pd);
    }
}
```

- Extending **`ResponseEntityExceptionHandler`** (Spring 3.2) makes all of Spring MVC's own errors (400 bad JSON, 405, 406, 415…) come back as `ProblemDetail` too. That's why the 405/406/415 bodies in section 14 have `title/status/detail` instead of the `timestamp/error/path` default.
- Validation errors are handled by **overriding** `handleMethodArgumentNotValid`. Writing a separate `@ExceptionHandler(MethodArgumentNotValidException.class)` while extending this class gives an "Ambiguous @ExceptionHandler method" error at startup, because the base class already handles it.
- Without extending it, Boot can do the same for its own errors with `spring.mvc.problemdetails.enabled=true` in `application.properties`.
- Catch-all for bugs: `@ExceptionHandler(Exception.class)` → 500 with a safe message. Never send stack traces to clients.

---

## 18. PUT vs PATCH vs POST

| | POST | PUT | PATCH |
|---|---|---|---|
| URL | collection `/products` | item `/products/101` | item `/products/101` |
| Body | new item | **full** new state | **only changed** fields |
| Missing field in body | default | becomes empty/default (whole thing replaced) | left unchanged |
| Idempotent | no | yes | not guaranteed |
| Who picks the id | server | client (URL) | — |

PUT `/products/101` with `{"name":"Iphone 17"}` (price missing) **replaces** the product, so price becomes 0 (Jackson 2) or 400 (Jackson 3 with `int`). PATCH `{"price":45000}` changes only the price. The lecturer's PUT has the id inside the body (`PUT /products`); the REST convention puts it in the URL (`PUT /products/101`) and ignores/validates any id in the body.

---

## 19. Filtering, sorting and pagination

```
GET /api/products?maxPrice=50000                 filter (implemented above)
GET /api/products?category=audio&sort=price,desc sort
GET /api/products?page=0&size=20                 pagination (never return 1 million rows at once)
GET /api/products/search?keyword=mic             search (lecturer's Part28)
```

Paging response usually includes metadata: `{"content":[...],"page":0,"size":20,"totalElements":134,"totalPages":7}`. With Spring Data JPA (next part) a controller can take a `Pageable` parameter and the repository returns a `Page<Product>`, so `?page=&size=&sort=` work almost for free.

---

## 20. CORS (lecturer's Part23)

The React app runs on `http://localhost:5173` (Vite) or `:3000`, the API on `http://localhost:8080`. Different **port** = different **origin** (origin = scheme + host + port). Browsers block JavaScript from reading responses from another origin unless the server allows it. The browser console shows:

```
Access to fetch at 'http://localhost:8080/api/products' from origin 'http://localhost:5173'
has been blocked by CORS policy: No 'Access-Control-Allow-Origin' header is present on the requested resource.
```

- **Same-origin policy** = the browser rule; **CORS** (Cross-Origin Resource Sharing) = the headers the server uses to relax it.
- Postman, curl and Java clients **ignore** CORS. It's a browser-only protection, so "works in Postman, fails in React" usually means CORS.
- For PUT/DELETE/JSON POST the browser first sends an **OPTIONS preflight** request, and only sends the real request if the answer allows it.

Fixes, from narrow to wide:

```java
@CrossOrigin                                        // lecturer: on the class, allows all origins
@CrossOrigin(origins = "http://localhost:5173")     // better: only your frontend

// Global (one place for all controllers)
@Configuration
public class CorsConfig implements WebMvcConfigurer {
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins("http://localhost:5173")
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE");
    }
}
```

Response header that makes it work: `Access-Control-Allow-Origin: http://localhost:5173` (or `*`). Once Spring Security is added (later part), CORS must also be enabled in the security configuration.

---

## 21. Statelessness, authentication and HTTPS

- REST servers don't keep `HttpSession` login state (unlike the Servlets part). Each request proves who it is:
  - **Basic auth**: `Authorization: Basic base64(user:pass)` (only over HTTPS).
  - **Bearer token / JWT**: log in once, receive a signed token, send `Authorization: Bearer <token>` with every request (lecturer's Part36–38).
  - **OAuth2**: "Login with Google/GitHub" (Part39).
  - **API keys**: `X-API-Key: ...` for server-to-server/public APIs.
- 401 = who are you? 403 = I know you, but no.
- Use **HTTPS** (HTTP + TLS) in production so tokens and data are encrypted.
- Other protections: rate limiting (429), input validation, never trusting ids/prices sent by the client.

---

## 22. Versioning, HATEOAS and the Richardson Maturity Model

**Versioning**: when you must change a response in a breaking way, keep the old one working for old clients:

| Way | Example |
|---|---|
| URI (most common) | `/api/v1/products`, `/api/v2/products` |
| Query parameter | `/api/products?version=2` |
| Header | `X-API-Version: 2` |
| Media type | `Accept: application/vnd.telusko.v2+json` |

Spring Framework 7 / Boot 4 also has built-in API versioning (`@GetMapping(path="/products", version="2")` with a configured version strategy).

**HATEOAS** (Hypermedia As The Engine Of Application State): responses carry links telling the client what it can do next, like links on a web page:

```json
{"id":101,"name":"Iphone","price":50000,
 "_links":{"self":{"href":"/api/products/101"},"all":{"href":"/api/products"}}}
```

Spring support: the `spring-boot-starter-hateoas` starter (`EntityModel`, `linkTo(methodOn(...))`).

**Richardson Maturity Model** (how "REST" an API is):

| Level | Description | Example |
|---|---|---|
| 0 | One URL, everything POST (RPC/SOAP style) | `POST /api` `{"action":"getProduct","id":101}` |
| 1 | Resources with their own URLs | `POST /products/101` |
| 2 | Resources + **correct HTTP methods and status codes** | `GET /products/101` → 200 / 404 (most real APIs, and our corrected app) |
| 3 | Level 2 + **hypermedia links** (HATEOAS) | responses include `_links` |

---

## 23. Calling a REST API from Java (your app as the client)

| Client | Since | Notes |
|---|---|---|
| `HttpURLConnection` | JDK 1.1 | Old, low-level |
| `java.net.http.HttpClient` | **Java 11** | Built into the JDK, sync + async, HTTP/2 |
| `RestTemplate` | Spring 3.0 | Classic Spring client, in maintenance mode |
| `WebClient` | Spring 5.0 | Reactive (needs WebFlux) |
| `RestClient` | **Spring 6.1** | Modern fluent API for normal (blocking) apps: use this in new Spring code |
| HTTP interfaces (`@HttpExchange`) | Spring 6.0 | Declare an interface, Spring implements the calls (like Feign) |

Plain JDK, run with `java ApiClient.java` (single-file source launch, Java 11+) while the server is up:

```java
import java.net.URI;
import java.net.http.*;

public class ApiClient {
    public static void main(String[] args) throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        String base = "http://localhost:8098/api/products";

        HttpRequest get = HttpRequest.newBuilder(URI.create(base + "/102")).GET().build();
        HttpResponse<String> r1 = client.send(get, HttpResponse.BodyHandlers.ofString());
        System.out.println(r1.statusCode() + " " + r1.body());

        HttpRequest post = HttpRequest.newBuilder(URI.create(base))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"name":"Webcam","price":3000}"""))         // text block, Java 15+
                .build();
        HttpResponse<String> r2 = client.send(post, HttpResponse.BodyHandlers.ofString());
        System.out.println(r2.statusCode() + " " + r2.headers().firstValue("Location").orElse("-") + " " + r2.body());
    }
}
```

Real output:

```
200 {"id":102,"name":"Canon Camera","price":70000}
201 http://localhost:8098/api/products/109 {"id":109,"name":"Webcam","price":3000}
```

Spring `RestClient` (inside a Spring app; Jackson converts JSON to your record for you):

```java
RestClient rest = RestClient.create("http://localhost:8098/api");
Product p = rest.get().uri("/products/{id}", 102).retrieve().body(Product.class);
List<Product> all = rest.get().uri("/products").retrieve()
        .body(new ParameterizedTypeReference<List<Product>>() {});
ResponseEntity<Product> created = rest.post().uri("/products")
        .contentType(MediaType.APPLICATION_JSON).body(new Product(null, "Webcam", 3000))
        .retrieve().toEntity(Product.class);
```

---

## 24. Documenting the API: OpenAPI / Swagger

**OpenAPI** (formerly Swagger) is a standard JSON/YAML description of an API: endpoints, parameters, bodies, responses. **Swagger UI** shows it as a web page where you can try requests (like a built-in Postman).

With the **springdoc-openapi** library (`org.springdoc:springdoc-openapi-starter-webmvc-ui`, pick the version that matches your Boot version) Spring generates it from your controllers:

- `http://localhost:8080/v3/api-docs` → OpenAPI JSON
- `http://localhost:8080/swagger-ui.html` → interactive page

Annotations like `@Operation(summary = "Get one product")` and `@Tag` add descriptions. For SOAP the matching thing is the WSDL.

---

## 25. Running the lecturer's projects on JDK 23+ (Lombok)

Old projects (Boot 3.3.2 + Lombok) failed to compile on JDK 25 with errors like `cannot find symbol: method getProdId()` (the Lombok-generated methods were missing). Two separate causes; **both** fixes were needed:

1. The old Lombok version doesn't support the new JDK → use a newer one (1.18.48 worked).
2. Since **JDK 23**, `javac` no longer runs annotation processors (Lombok is one) automatically → turn processing on with `-proc:full`.

One-time, from the command line:

```bash
# Linux / macOS
./mvnw spring-boot:run -Dlombok.version=1.18.48 -Dmaven.compiler.proc=full
```
```bat
:: Command Prompt
mvnw spring-boot:run -Dlombok.version=1.18.48 -Dmaven.compiler.proc=full
```
```powershell
# PowerShell: quote every -D argument, or PowerShell splits it at the dot
.\mvnw spring-boot:run "-Dlombok.version=1.18.48" "-Dmaven.compiler.proc=full"
```

Permanent: add to `<properties>` in `pom.xml`:

```xml
<lombok.version>1.18.48</lombok.version>
<maven.compiler.proc>full</maven.compiler.proc>
```

(Or use Java records and skip Lombok, like the corrected app.)

---

## 26. Common errors and what they mean

| Symptom | Cause | Fix |
|---|---|---|
| 404 for a URL you wrote | Typo, missing class-level prefix (`/api`), controller outside the main class's package (component scan doesn't find it) | Check the mapping; put controllers in sub-packages of the `@SpringBootApplication` class |
| 405 Method Not Allowed | Wrong method (DELETE on a GET-only URL) | Use the mapped method; check `Allow` header |
| 415 Unsupported Media Type | Body sent as form data/text, not JSON | Send `Content-Type: application/json` (Postman: Body → raw → JSON) |
| 400 "JSON parse error" | Broken JSON, wrong types, missing `int` field in Jackson 3 | Fix JSON; use wrapper types for optional fields |
| 406 Not Acceptable | `Accept` asks for a format the app can't produce | Ask for JSON or add a converter (Jackson XML) |
| Fields are null after POST | JSON keys don't match Java names (`name` vs `prodName`), no setters/no-arg constructor, forgot `@RequestBody` | Match names or use `@JsonProperty`; add `@RequestBody` |
| Empty `{}` in response | Class has no getters (Lombok not running) | Add getters / fix Lombok (section 25) / use a record |
| Works in Postman, fails in browser | CORS | `@CrossOrigin` / global CORS config |
| `Port 8080 was already in use` | Another app/old run | Stop it, or change `server.port` |
| 500 Internal Server Error | Uncaught exception | Read the server log; add exception handlers |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Web service | Program-to-program communication over the network (HTTP) |
| API | The operations a service offers: URLs, methods, request/response formats |
| SOAP | Protocol, XML envelope only, WSDL contract, mostly POST, heavy |
| REST | Architectural style (Fielding, 2000): resources + HTTP methods + representations (JSON) |
| REST constraints | Client-server, stateless, cacheable, uniform interface, layered, code on demand (optional) |
| Resource / URI | Noun, plural: `/api/products`, `/api/products/{id}` |
| CRUD ↔ HTTP | Create POST, Read GET, Update PUT/PATCH, Delete DELETE |
| Safe | GET, HEAD, OPTIONS: no change on server |
| Idempotent | GET, PUT, DELETE (+ HEAD, OPTIONS); POST is not |
| Status codes | 200 OK, 201 Created (+Location), 204 No Content, 400, 401, 403, 404, 405, 406, 415, 500 |
| JSON | `{}` object, `[]` array, strings in double quotes, number, true/false, null |
| Content-Type / Accept | Format of the body sent / format wanted back |
| Jackson | Java ↔ JSON; serialization on return, deserialization for `@RequestBody`; Boot 4 = Jackson 3 (`tools.jackson`) |
| Jackson 3 gotcha | Missing JSON field for a primitive `int` → 400; use `Integer` for optional fields |
| `@RestController` | `@Controller` + `@ResponseBody` (Spring 4.0) |
| `@GetMapping` etc. | Shortcuts for `@RequestMapping(method=...)` (Spring 4.3) |
| `@PathVariable` / `@RequestParam` | `/products/102` / `/products?maxPrice=500` |
| `@RequestBody` | JSON body → Java object |
| `ResponseEntity` | Status + headers + body; `created(uri)`, `noContent()`, `notFound()` |
| Validation | `spring-boot-starter-validation`, `@Valid` + `@NotBlank`, `@Min`… → 400 |
| Global errors | `@RestControllerAdvice` + `@ExceptionHandler`, `ProblemDetail` (RFC 9457, `application/problem+json`) |
| PUT vs PATCH | Replace everything vs change some fields |
| CORS | Browser blocks other origins; fix with `@CrossOrigin` / `WebMvcConfigurer.addCorsMappings` |
| Lecturer's bugs | "No Item" with 200 instead of 404; `index = 0` makes PUT/DELETE of a missing id hit the first product |
| Testing tools | Postman, curl (`curl.exe` in PowerShell), `Invoke-RestMethod` |
| Java clients | `HttpClient` (Java 11), `RestClient` (Spring 6.1), `RestTemplate` (old), `WebClient` (reactive) |
| Versioning | `/api/v1/...`, header, media type |
| Richardson levels | 0 one endpoint, 1 resources, 2 methods + status codes, 3 HATEOAS |
| OpenAPI | API description; springdoc → `/v3/api-docs`, `/swagger-ui.html` |
| JDK 23+ Lombok | New Lombok + `-Dmaven.compiler.proc=full` |

---

## Check Yourself

1. What is the difference between a web page served by a JSP and a REST API response?
<details><summary>Answer</summary>The JSP returns finished HTML for a browser to display. A REST API returns only data (usually JSON), and the client (React, a mobile app, another server) decides how to use or display it. One API can serve many different clients.</details>

2. Give three differences between SOAP and REST.
<details><summary>Answer</summary>SOAP is a protocol, REST is an architectural style. SOAP uses only XML in an Envelope, REST can use JSON/XML/anything. SOAP describes operations with a WSDL and sends mostly POST to one endpoint; REST uses resource URLs + HTTP methods (GET, POST, PUT, DELETE) and is easily cached and lighter.</details>

3. What does "stateless" mean, and why does it help scaling?
<details><summary>Answer</summary>Each request contains everything the server needs (e.g. the token); the server stores no session for the client between requests. So any of many server copies behind a load balancer can answer any request.</details>

4. Rewrite these as REST endpoints: `/getAllUsers`, `/deleteUser?id=5`, `/addOrderForUser?userId=5`.
<details><summary>Answer</summary>`GET /api/users`, `DELETE /api/users/5`, `POST /api/users/5/orders`.</details>

5. Which HTTP methods are idempotent? Is DELETE still idempotent if the second call returns 404?
<details><summary>Answer</summary>GET, HEAD, OPTIONS, PUT, DELETE (PATCH not guaranteed, POST not). Yes: idempotency is about the server's state, not the response code. After the first DELETE the item is gone; further calls change nothing.</details>

6. What status code and header should a successful POST that creates a product return?
<details><summary>Answer</summary>201 Created with a `Location` header pointing to the new resource (e.g. `/api/products/104`), usually with the created object in the body. In Spring: `ResponseEntity.created(location).body(saved)`.</details>

7. 401 vs 403? 404 vs 405? 406 vs 415?
<details><summary>Answer</summary>401: not authenticated; 403: authenticated but not allowed. 404: no such resource/URL; 405: URL exists but not for this method. 406: server can't produce the format in `Accept`; 415: server can't read the format in `Content-Type`.</details>

8. What do `Content-Type` and `Accept` mean in a request?
<details><summary>Answer</summary>`Content-Type` = the format of the body being sent. `Accept` = the formats the client wants in the response. The server uses them for content negotiation.</details>

9. What is the difference between `@Controller` and `@RestController`?
<details><summary>Answer</summary>`@Controller` methods return a view name (a JSP/template). `@RestController` = `@Controller` + `@ResponseBody`, so the returned value itself is written into the response body (Strings as text, objects as JSON via Jackson).</details>

10. `@PathVariable` vs `@RequestParam`, with an example of each.
<details><summary>Answer</summary>`@PathVariable` reads part of the path: `/products/{id}` → `/products/102`, identifies the resource. `@RequestParam` reads the query string: `/products?maxPrice=500`, used for filters, sorting, paging; can be optional or have a default.</details>

11. Why does the lecturer's `Product` need a no-arg constructor and setters (or Lombok `@NoArgsConstructor` + `@Data`)?
<details><summary>Answer</summary>For `@RequestBody`, Jackson creates an empty object with the no-arg constructor and fills it with the setters. For responses it reads the getters. A record instead uses its canonical constructor and component accessors.</details>

12. What happens in the lecturer's code on `DELETE /products/999`, and why?
<details><summary>Answer</summary>It deletes the first product in the list and answers 200. `index` starts at 0, and if no product matches, `products.remove(0)` runs. Fix: start with `-1` and throw/return 404, or use `removeIf` and check its boolean result.</details>

13. What's wrong with returning `new Product(100, "No Item", 0)` for a missing id?
<details><summary>Answer</summary>The client gets 200 OK with fake data and can't tell the product doesn't exist. It should get 404 (via `ResponseEntity.notFound()` or an exception mapped to 404).</details>

14. In Spring Boot 4, a POST `{"name":"Laptop","price":90000}` to a `record Product(int id, ...)` returns 400. Why, and how do you fix it?
<details><summary>Answer</summary>Boot 4 uses Jackson 3, where `FAIL_ON_NULL_FOR_PRIMITIVES` is on by default, so a missing value can't be put into the `int id`. Use `Integer id` (or a separate request DTO without an id).</details>

15. How do you make validation work on a request body, and what does the client get when it fails?
<details><summary>Answer</summary>Add `spring-boot-starter-validation`, put constraints (`@NotBlank`, `@Min`…) on the fields and `@Valid` before `@RequestBody`. Failure throws `MethodArgumentNotValidException` → 400, which a handler can turn into a ProblemDetail listing the bad fields.</details>

16. What is `ProblemDetail`, and what does extending `ResponseEntityExceptionHandler` give you?
<details><summary>Answer</summary>A standard error body from RFC 9457 (`type`, `title`, `status`, `detail`, `instance` + extra properties) sent as `application/problem+json` (Spring 6.0+). Extending `ResponseEntityExceptionHandler` in a `@RestControllerAdvice` makes all built-in Spring MVC errors (400, 405, 406, 415…) use that format too; you customise them by overriding methods like `handleMethodArgumentNotValid`.</details>

17. PUT vs PATCH: what happens to fields you leave out?
<details><summary>Answer</summary>PUT replaces the whole resource, so missing fields become empty/default (or the request is rejected). PATCH changes only the fields you send, and the rest stay as they were.</details>

18. The API works from Postman but the React app shows "blocked by CORS policy". Why, and how do you fix it?
<details><summary>Answer</summary>The React app's origin (e.g. localhost:5173) differs from the API's (localhost:8080), and browsers block cross-origin reads unless the server sends `Access-Control-Allow-Origin`. Postman isn't a browser, so it ignores CORS. Fix with `@CrossOrigin(origins = "http://localhost:5173")` or a global `addCorsMappings` config.</details>

19. Why does the corrected service use `ConcurrentHashMap` and `AtomicInteger` instead of `ArrayList` and `int`?
<details><summary>Answer</summary>The service is one singleton object used by many Tomcat request threads at the same time; plain collections and `nextId++` are not thread-safe. The map also gives O(1) lookup by id.</details>

20. Name the levels of the Richardson Maturity Model. Which level is a typical Spring CRUD API?
<details><summary>Answer</summary>0: one endpoint, everything POST; 1: resources; 2: resources + proper HTTP methods and status codes; 3: plus hypermedia links (HATEOAS). A typical Spring CRUD API, including our corrected one, is level 2.</details>

21. How do you send a JSON POST from PowerShell 5.1 without escaping quotes?
<details><summary>Answer</summary>`$body = @{ name = "Keyboard"; price = 2500 } | ConvertTo-Json` then `Invoke-RestMethod -Method Post -Uri $B -ContentType "application/json" -Body $body`. (With `curl.exe` you'd need `\"` inside the JSON.)</details>

22. The lecturer's Boot 3.3 project fails on JDK 25 with "cannot find symbol getProdId()". What two things fix it?
<details><summary>Answer</summary>A newer Lombok (`-Dlombok.version=1.18.48`) because the old one doesn't support JDK 25, and `-Dmaven.compiler.proc=full` because since JDK 23 javac doesn't run annotation processors by default. Both are needed.</details>
