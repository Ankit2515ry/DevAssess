# Project Using Spring Boot MVC (E-commerce)

- **Video:** [starts at 39:55:47](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=143747s)
- **Lecturer's code:** [spring6yt](https://github.com/navinreddy20/spring6yt), one folder per step, plus the React frontend in the same repo:

| Folder | Adds |
|---|---|
| `Part21-Project using Spring Project Setup with Model` | Project, `Product` entity, `/api/home` |
| `Part22-Project using Spring Loading data in H2` | Repo, service, `GET /api/products`, `data.sql` |
| `Part23-Project using Spring CORS Error in Spring Boot` | `@CrossOrigin` |
| `Part24-Project using Spring Response Entity and GetById` | `ResponseEntity`, `GET /api/product/{id}` with 404, `@JsonFormat` |
| `Part25-Project using Spring Add Project with Image` | `POST /api/product` (multipart: JSON + image), image fields with `@Lob` |
| `Part26-Project using Spring Fetching Image` | `GET /api/product/{id}/image` |
| `Part27-Project using Spring Update and Delete` | `PUT /api/product/{id}`, `DELETE /api/product/{id}` |
| `Part28-Project using Spring Search Feature` | `GET /api/products/search?keyword=…` (JPQL) |
| `ecom-frontend-3-yt` | React + Vite UI that calls these endpoints |

  The same project also appears in [spring6-course](https://github.com/navinreddy20/spring6-course) → `16 Project using Spring Boot MVC` (package `springecom`, steps 16.x).

- **Tested here with:** JDK 25, each Part as committed (Spring Boot 3.3.2, H2), tested with curl on port 8096. The frontend was installed and built with Node 23 / npm 10 (`npm install` + `npm run build` succeeded). A fixed version (section 13) was also built and tested. All outputs are real.

---

## 1. The project

A small online shop: list products, view one, add a product with a picture, update, delete, search, and a cart.

```
 Browser  ──  React app (Vite dev server, http://localhost:5173)
                 │  axios: GET/POST/PUT/DELETE  http://localhost:8080/api/...
                 ▼
 Spring Boot (Tomcat :8080)
   ProductController  (@RestController, @RequestMapping("/api"), @CrossOrigin)
        │
   ProductService     (@Service)          ← business logic, image handling
        │
   ProductRepo        (JpaRepository)     ← Spring Data JPA (15_spring_data_jpa.md)
        │
   H2 in-memory DB    (jdbc:h2:mem:telusko)
```

Final API (Part28):

| Method + path | Body / params | Returns |
|---|---|---|
| `GET /api/products` | – | `200` list |
| `GET /api/product/{id}` | – | `200` product or `404` |
| `POST /api/product` | multipart: `product` (JSON) + `imageFile` | `201` saved product, or `500` + message |
| `GET /api/product/{id}/image` | – | `200` image bytes with its `Content-Type` |
| `PUT /api/product/{id}` | multipart: `product` + `imageFile` | `200 "updated"` |
| `DELETE /api/product/{id}` | – | `200 "Deleted"` / `404 "Product not found"` |
| `GET /api/products/search` | `?keyword=` | `200` list |

This is "Spring Boot MVC" in the REST sense: `DispatcherServlet` → controller → JSON (from [13_spring_boot_rest_api.md](13_spring_boot_rest_api.md)). The UI is a separate React app, not JSP views.

---

## 2. The React frontend (`ecom-frontend-3-yt`)

You don't need to know React for this part. It's just a client that calls the API, like Postman.

| File | Calls |
|---|---|
| `src/axios.jsx` | `axios.create({ baseURL: "http://localhost:8080/api" })` |
| `Home.jsx` | `GET /products`, then `GET /product/{id}/image` for each card |
| `Product.jsx` | `GET /product/{id}`, its image, `DELETE /product/{id}` |
| `AddProduct.jsx` | `POST /product` with `FormData` (section 8) |
| `Navbar.jsx` | `GET /products`, search `GET /products/search?name=…` (mismatch, section 12) |
| `Cart.jsx` | On checkout: `PUT /product/{id}` with reduced `stockQuantity` and the image again |
| `Context/Context.jsx` | Cart state kept in `localStorage` |

Stack: React 18, Vite 5, axios, Bootstrap, react-router-dom.

Running it (needs [Node.js](https://nodejs.org) LTS):

```bash
# Linux / macOS / Command Prompt / PowerShell (same commands)
cd ecom-frontend-3-yt
npm install          # downloads dependencies into node_modules
npm run dev          # Vite dev server, prints  Local: http://localhost:5173/
```

Start the Spring Boot app on **8080** first (the URLs are hard-coded to `localhost:8080`).

Routes: `/` (home), `/add_product`, `/product/:id`, `/cart`. There is **no update page**: `Product.jsx` navigates to `/product/update/:id`, but no route exists and the Update button is commented out. The only PUT the UI sends is the cart checkout.

---

## 3. Project setup and the model (Part21)

**start.spring.io**: Maven, Java 21, Boot 3.3.x, group `com.telusko`, artifact `ecom-proj`. Dependencies: **Spring Web**, **Spring Data JPA**, **H2 Database**, **Lombok**, **Spring Boot DevTools**.

`application.properties`:

```properties
spring.application.name=ecom-proj
spring.datasource.url=jdbc:h2:mem:telusko
spring.datasource.driverClassName=org.h2.Driver

spring.jpa.show-sql=true
spring.jpa.hibernate.ddl-auto=update
```

`Product` (Part21):

```java
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Data
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;
    private String name;
    private String desc;
    private String brand;
    private BigDecimal price;
    private String category;
    private Date releaseDate;
    private boolean available;
    private int quantity;
}
```

Controller (Part21):

```java
@RestController
@RequestMapping("/api")              // prefix for every method in this class
public class ProductController {

    @RequestMapping("/home")
    public String greet() {
        return "Hello World";
    }
}
```

Real run: `GET /api/home` → `Hello World`. Generated table:

```
create table product (id integer generated by default as identity, available boolean not null, brand varchar(255),
  category varchar(255), desc varchar(255), name varchar(255), price numeric(38,2), quantity integer not null,
  release_date timestamp(6), primary key (id))
```

Field type choices:

| Field | Type | Why / note |
|---|---|---|
| `id` | `int` + `@GeneratedValue(IDENTITY)` | DB assigns 1, 2, 3… (`generated by default as identity`) |
| `price` | **`BigDecimal`** → `numeric(38,2)` | Exact decimals for money; `double` has rounding errors (`0.1 + 0.2 = 0.30000000000000004`) |
| `releaseDate` | `java.util.Date` → `timestamp(6)` | Works, but `java.time.LocalDate` → `date` is the modern choice (section 7) |
| `available` | `boolean` → `boolean not null` | |
| `desc` | `String` | **`desc` is an SQL keyword** (`order by x desc`). H2 accepted it; PostgreSQL rejects it: `ERROR: syntax error at or near "desc"` (tested with `create table t (id int, desc varchar(255))`). Fix: `@Column(name = "description")` or rename the field |

Lombok: `@Data` = getters, setters, `toString`, `equals`, `hashCode`; `@NoArgsConstructor` (needed by JPA and Jackson); `@AllArgsConstructor`.

`@RequestMapping("/api")` on the class + `@GetMapping("/products")` on a method = `/api/products`.

---

## 4. Loading data and listing products (Part22)

```java
@Repository
public interface ProductRepo extends JpaRepository<Product, Integer> {
}
```

```java
@Service
public class ProductService {

    @Autowired
    private ProductRepo repo;

    public List<Product> getAllProducts() {
        return repo.findAll();
    }
}
```

```java
@Autowired
private ProductService service;

@GetMapping("/products")
public List<Product> getAllProducts() {
    return service.getAllProducts();
}
```

Sample data in `src/main/resources/data.sql` (5 cars):

```sql
INSERT INTO product (name, desc, brand, price, category, release_date, available, quantity)
VALUES ('Tata Nexon', 'A compact SUV with excellent safety features and performance.', 'Tata Motors', 750000.00, 'Cars',
        '2024-01-15', true, 50),
       ('Maruti Suzuki Swift', 'A popular hatchback known for its fuel efficiency and reliability.', 'Maruti Suzuki',
        550000.00, 'Cars', '2024-02-01', true, 100),
       ...
```

and in `application.properties`:

```properties
spring.jpa.defer-datasource-initialization=true    # run data.sql after Hibernate creates the table
```

(Without it `data.sql` runs first and fails with `Table "PRODUCT" not found`; see [15_spring_data_jpa.md](15_spring_data_jpa.md), section 17.)

Real response:

```json
[{"id":1,"name":"Tata Nexon","desc":"A compact SUV with excellent safety features and performance.","brand":"Tata Motors",
  "price":750000.00,"category":"Cars","releaseDate":"2024-01-14T18:30:00.000+00:00","available":true,"quantity":50}, ...]
```

5 products. Note `releaseDate`: the SQL said `2024-01-15`, but JSON shows **`2024-01-14T18:30:00.000+00:00`**. The `timestamp` is midnight in the JVM's time zone (IST, +05:30), and Jackson writes a `java.util.Date` in **UTC**, which is 18:30 the day before. Section 7 shows where this turns into a real bug.

---

## 5. CORS (Part23)

Open the React app (`http://localhost:5173`) against Part22 and the products don't load. The browser console shows:

```
Access to XMLHttpRequest at 'http://localhost:8080/api/products' from origin 'http://localhost:5173'
has been blocked by CORS policy: No 'Access-Control-Allow-Origin' header is present on the requested resource.
```

**Origin** = scheme + host + port. `http://localhost:5173` and `http://localhost:8080` are **different origins** (different port).

**Same-origin policy**: a browser lets JavaScript read responses only from its own origin, unless the server opts in with **CORS** (Cross-Origin Resource Sharing) headers. Two key points:

- It's enforced **by the browser**, not the server. curl and Postman ignore it, which is why the API "works in Postman but not in the browser".
- The request usually **does reach** the server; the browser just refuses to hand the response to the page.

**Preflight**: for "non-simple" requests (PUT, DELETE, `Content-Type: application/json`, custom headers), the browser first sends `OPTIONS` asking permission, and only sends the real request if the answer allows it.

Fix (Part23): one annotation on the controller.

```java
@RestController
@RequestMapping("/api")
@CrossOrigin                      // allow all origins (*) for this controller
public class ProductController { ... }
```

Real test (curl sending the `Origin` header a browser would send):

| Request | Part22 (no `@CrossOrigin`) | Part23 (`@CrossOrigin`) |
|---|---|---|
| `GET /api/products`, `Origin: http://localhost:5173` | `200`, **no** `Access-Control-Allow-Origin` → browser blocks | `200` + `Access-Control-Allow-Origin: *` |
| Preflight `OPTIONS` for `PUT` | `403 Invalid CORS request` | (on Part28, `/api/product/1`) `200` + `Access-Control-Allow-Origin: *`, `Access-Control-Allow-Methods: PUT`, `Access-Control-Allow-Headers: content-type`, `Access-Control-Max-Age: 1800` |

`Max-Age: 1800`: the browser caches the preflight answer for 30 minutes.

Better options:

```java
@CrossOrigin(origins = "http://localhost:5173")          // only the React dev server
```

```java
@Configuration
public class CorsConfig implements WebMvcConfigurer {     // global, all controllers
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins("http://localhost:5173")
                .allowedMethods("GET", "POST", "PUT", "DELETE");
    }
}
```

`*` is fine for learning; in production list the real frontend origin. (With Spring Security, which comes next, CORS must also be enabled in the security config.)

---

## 6. `ResponseEntity` and get by id (Part24)

So far methods returned the body only, and the status was always 200. **`ResponseEntity<T>`** (`org.springframework.http`, since Spring 3.0) = **status + headers + body**.

```java
@GetMapping("/products")
public ResponseEntity<List<Product>> getAllProducts() {
    return new ResponseEntity<>(service.getAllProducts(), HttpStatus.OK);
}

@GetMapping("/product/{id}")
public ResponseEntity<Product> getProduct(@PathVariable int id) {
    Product product = service.getProduct(id);
    if (product != null) {
        return new ResponseEntity<>(product, HttpStatus.OK);
    } else {
        return new ResponseEntity<>(HttpStatus.NOT_FOUND);
    }
}
```

```java
// service
public Product getProduct(int id) {
    return repo.findById(id).orElse(null);
}
```

Real run:

```
GET /api/product/1   → 200 {"id":1,"name":"Tata Nexon",...,"releaseDate":"14-01-2024",...}
GET /api/product/99  → 404, empty body
```

This fixes the old "200 with an empty object" problem from [15_spring_data_jpa.md](15_spring_data_jpa.md), section 18.

Ways to build a `ResponseEntity`:

| Constructor style (lecturer) | Builder style (same result) |
|---|---|
| `new ResponseEntity<>(body, HttpStatus.OK)` | `ResponseEntity.ok(body)` |
| `new ResponseEntity<>(HttpStatus.NOT_FOUND)` | `ResponseEntity.notFound().build()` |
| `new ResponseEntity<>(saved, HttpStatus.CREATED)` | `ResponseEntity.status(HttpStatus.CREATED).body(saved)` |
| – | `ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(bytes)` (section 9) |
| – | `ResponseEntity.noContent().build()` (204) |

With `Optional` the whole method can be one line:

```java
return repo.findById(id).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
```

---

## 7. Date format with `@JsonFormat` (Part24), and the off-by-one-day bug

Part24 adds:

```java
@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "dd-MM-yyyy")
private Date releaseDate;
```

Real output for Tata Nexon (released **2024-01-15** in `data.sql`): **`"releaseDate":"14-01-2024"`**, one day early.

Why: `@JsonFormat` formats in **UTC** unless you give a `timezone`, and the stored value is midnight IST = 18:30 UTC the previous day (the same shift seen in section 4).

Fixes:

```java
@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "dd-MM-yyyy", timezone = "Asia/Kolkata")
private Date releaseDate;
```

or better, use a date type with **no time zone**:

```java
private LocalDate releaseDate;      // java.time (Java 8) → SQL "date"; JSON "2024-01-15"
```

The fixed version (section 13) uses `LocalDate`: table column `release_date date`, JSON `"releaseDate":"2024-01-15"`.

The lecturer removes `@JsonFormat` again in Part25, because the React date input sends `yyyy-MM-dd`. With `Date` and no annotation, Jackson accepts `"2024-01-15"`, but `"15-01-2024"` gives **400 Bad Request** (tested).

---

## 8. Add a product with an image (Part25)

A JSON body can't carry a file nicely, so the request is **`multipart/form-data`**: one request with several named **parts**, like an HTML form with a file input.

```
POST /api/product   Content-Type: multipart/form-data; boundary=----X
------X
Content-Disposition: form-data; name="product"
Content-Type: application/json

{"name":"Shure Mic","desc":"Studio microphone","brand":"Shure","price":10000, ...}
------X
Content-Disposition: form-data; name="imageFile"; filename="mic.png"
Content-Type: image/png

<binary bytes>
------X--
```

Model changes (Part25):

```java
private int stockQuantity;          // renamed from quantity

private String imageName;           // "mic.png"
private String imageType;           // "image/png"
@Lob
private byte[] imageData;           // the file itself
```

`@Lob` (Large OBject) → `image_data blob` in H2 (`bytea` on PostgreSQL).

Controller:

```java
@PostMapping("/product")
public ResponseEntity<?> addProduct(@RequestPart Product product, @RequestPart MultipartFile imageFile) {
    try {
        Product product1 = service.addProduct(product, imageFile);
        return new ResponseEntity<>(product1, HttpStatus.CREATED);
    } catch (Exception e) {
        return new ResponseEntity<>(e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
```

Service:

```java
public Product addProduct(Product product, MultipartFile imageFile) throws IOException {
    product.setImageName(imageFile.getOriginalFilename());
    product.setImageType(imageFile.getContentType());
    product.setImageData(imageFile.getBytes());

    return repo.save(product);
}
```

- `@RequestPart`: binds one part of a multipart request. For `product` it uses the part's `Content-Type` (`application/json`) to convert with Jackson; for `MultipartFile` it gives the file.
- `ResponseEntity<?>`: the body is a `Product` on success, a `String` on error, so the type is a wildcard.
- `MultipartFile` (`org.springframework.web.multipart`): `getOriginalFilename()`, `getContentType()`, `getBytes()`, `getSize()`, `isEmpty()`, `getInputStream()`, `transferTo(File)`.

| Annotation | Reads | Example |
|---|---|---|
| `@RequestBody` | Whole body (JSON) | `POST` with `application/json` |
| `@RequestPart` | One part of a multipart body (JSON or file) | JSON + image together |
| `@RequestParam` | Query string / simple form field / a file | `?keyword=x`, also `MultipartFile` |
| `@PathVariable` | URL segment | `/product/{id}` |

The React side (`AddProduct.jsx`) builds the same thing:

```js
const formData = new FormData();
formData.append("imageFile", image);
formData.append("product", new Blob([JSON.stringify(product)], { type: "application/json" }));
axios.post("http://localhost:8080/api/product", formData,
           { headers: { "Content-Type": "multipart/form-data" } });
```

The JSON is wrapped in a `Blob` with type `application/json` so its part gets the right `Content-Type`.

curl (Linux, Git Bash; in PowerShell use `curl.exe`; in Command Prompt the same line works with `curl`):

```bash
curl -F "product=@mic.json;type=application/json" -F "imageFile=@mic.png" http://localhost:8080/api/product
```

Real results (Part28 code):

| Request | Result |
|---|---|
| `mic.json` + `mic.png` | `201 {"id":1,"name":"Shure Mic",…,"imageName":"mic.png","imageType":"image/png","imageData":"iVBORw0KGgo…"}` |
| `sony.json` + `sony.svg` | `201` |
| `product` part sent **without** `;type=application/json` | `415 Unsupported Media Type` · `Content-Type 'application/octet-stream' is not supported` |
| `releaseDate":"15-01-2024"` | `400 Bad Request` |

`imageData` comes back as a **Base64 string** inside every JSON product (Jackson encodes `byte[]` as Base64). The 4,126-byte SVG became 5,518 characters, and `GET /api/products` returns every image. With real photos that's megabytes per list call. Mark it `@JsonIgnore` (section 13); the UI loads images through the image endpoint anyway.

Upload limits: Spring Boot allows **1 MB per file and 10 MB per request** by default. Bigger photos fail with `MaxUploadSizeExceededException`. Raise them with:

```properties
spring.servlet.multipart.max-file-size=5MB
spring.servlet.multipart.max-request-size=10MB
```

**The sample data stopped loading.** In Part25 the lecturer renamed `data.sql` to `data1.sql`, so Spring Boot no longer runs it and the app starts with **no products** (`GET /api/products` → `[]`). Products are now added through the UI with images. Forcing it with `--spring.sql.init.data-locations=classpath:data1.sql` fails, because the field was renamed:

```
Caused by: org.h2.jdbc.JdbcSQLSyntaxErrorException: Column "QUANTITY" not found; SQL statement:
```

To bring it back, use `stock_quantity` in the SQL and rename the file to `data.sql`.

---

## 9. Fetch the image (Part26)

```java
@GetMapping("/product/{productId}/image")
public ResponseEntity<byte[]> getImageByProductId(@PathVariable int productId) {
    Product product = service.getProduct(productId);
    byte[] imageFile = product.getImageData();

    return ResponseEntity.ok().contentType(MediaType.valueOf(product.getImageType())).body(imageFile);
}
```

- Returns raw bytes, not JSON. `contentType(...)` sets `Content-Type: image/png`, so a browser shows the picture (open the URL directly to see it).
- `MediaType.valueOf("image/png")` turns the stored string back into a media type.

Real run:

```
GET /api/product/1/image  →  HTTP/1.1 200  Content-Type: image/png  Content-Length: 70   (bytes identical to mic.png)
GET /api/product/99/image →  500 Internal Server Error
   Servlet.service() ... threw exception [Request processing failed: java.lang.NullPointerException ...
```

For a missing id, `getProduct` returns `null` and `product.getImageData()` throws a **NullPointerException** → 500. Fix: `if (product == null) return ResponseEntity.notFound().build();` (tested in section 13 → 404).

React (`Home.jsx`) fetches each product's image as a blob and turns it into a URL for `<img>`:

```js
const response = await axios.get(`http://localhost:8080/api/product/${product.id}/image`, { responseType: "blob" });
const imageUrl = URL.createObjectURL(response.data);
```

---

## 10. Update and delete (Part27)

```java
@PutMapping("/product/{id}")
public ResponseEntity<String> updateProduct(@PathVariable int id, @RequestPart Product product, @RequestPart MultipartFile imageFile) {

    Product product1 = null;
    try {
        product1 = service.updateProduct(id, product, imageFile);
    } catch (IOException e) {
        return new ResponseEntity<>("Failed to update", HttpStatus.BAD_REQUEST);
    }
    if (product1 != null) {
        return new ResponseEntity<>("updated", HttpStatus.OK);
    } else {
        return new ResponseEntity<>("Failed to update", HttpStatus.BAD_REQUEST);
    }
}

@DeleteMapping("/product/{id}")
public ResponseEntity<String> deleteProduct(@PathVariable int id) {
    Product product = service.getProduct(id);
    if (product != null) {
        service.deleteProduct(id);
        return new ResponseEntity<>("Deleted", HttpStatus.OK);
    } else {
        return new ResponseEntity<>("Product not found", HttpStatus.NOT_FOUND);
    }
}
```

```java
// service
public Product updateProduct(int id, Product product, MultipartFile imageFile) throws IOException {
    product.setImageName(imageFile.getOriginalFilename());
    product.setImageType(imageFile.getContentType());
    product.setImageData(imageFile.getBytes());
    return repo.save(product);
}

public void deleteProduct(int id) {
    repo.deleteById(id);
}
```

Real results (starting with 1 Shure Mic, 2 Sony Headphones):

| Request | Response | What really happened |
|---|---|---|
| `PUT /api/product/1`, body `"id":1`, new name/price, image | `200 updated` | Product 1 updated (`Shure Mic SM7B`, 9000) ✔ |
| `PUT /api/product/1`, body **without** `id` | `200 updated` | A **new product 3** was created; product 1 unchanged |
| `PUT /api/product/77`, body `"id":77` | `200 updated` | A **new product 4** was created (not 77) |
| `PUT /api/product/1` **without** `imageFile` | `400` · `MissingServletRequestPartException` | Image is required even if unchanged |
| `DELETE /api/product/2` | `200 Deleted` | ✔ |
| `DELETE /api/product/2` again | `404 Product not found` | ✔ (the check before delete works) |

Why the PUT surprises:

1. The `{id}` in the URL is **never used**: `updateProduct` ignores its `id` parameter and saves whatever id is in the JSON.
2. No id in JSON → `id = 0` (primitive `int`) → Spring Data treats it as **new** → INSERT (see [15_spring_data_jpa.md](15_spring_data_jpa.md), section 7).
3. Unknown id 77 → `merge` finds no row → inserts a new row, and `IDENTITY` assigns the next id (4).
4. `repo.save()` never returns `null`, so the `"Failed to update"` branch can't happen.

The React cart works because it sends the full product **with its id** (`{ ...rest, stockQuantity: updatedStockQuantity }`) plus the re-downloaded image. Section 13 shows a fixed version.

---

## 11. Search (Part28)

```java
public interface ProductRepo extends JpaRepository<Product, Integer> {
    @Query("SELECT p from Product p WHERE " +
            "LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(p.desc) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(p.brand) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(p.category) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    List<Product> searchProducts(String keyword);
}
```

```java
@GetMapping("/products/search")
public ResponseEntity<List<Product>> searchProducts(@RequestParam String keyword) {
    List<Product> products = service.searchProducts(keyword);
    System.out.println("searching with " + keyword);
    return new ResponseEntity<>(products, HttpStatus.OK);
}
```

- JPQL with a named parameter `:keyword` (matched by the method parameter's name; Boot compiles with `-parameters`).
- `LOWER(...) LIKE LOWER(CONCAT('%', :keyword, '%'))` = case-insensitive "contains" across four fields. The derived-query equivalent would be `findByNameContainingIgnoreCaseOrDescContainingIgnoreCaseOrBrandContainingIgnoreCaseOrCategoryContainingIgnoreCase(...)`, which shows why `@Query` is nicer here.
- `@RequestParam String keyword` reads `?keyword=...` and is **required** by default.

Real results:

| Request | Result |
|---|---|
| `?keyword=sony` | `Sony Headphones` (brand "Sony", case ignored) |
| `?keyword=PHONE` | `Shure Mic` **and** `Sony Headphones`: the mic's description "Studio micro**phone**" matches too |
| `?name=sony` (what the React Navbar sends) | **`400 Bad Request`** · `MissingServletRequestParameterException: Required request parameter 'keyword' ...` |

So the search box in the provided frontend doesn't work against this backend as committed. Fix either side:

```js
// Navbar.jsx
axios.get(`http://localhost:8080/api/products/search?keyword=${value}`)
```

or accept `name` on the server: `@RequestParam("name") String keyword` (the fixed version in section 13 accepts both).

---

## 12. Storing images: database vs file storage

The project keeps image bytes in the database (`@Lob byte[]`). That's simple and fine for learning.

| | In DB (`@Lob`) | File system / cloud storage (S3, Cloudinary…) |
|---|---|---|
| Setup | none | folder or bucket + config |
| DB size, backups | grow quickly | small (only a path/URL stored) |
| Serving | through your API every time | directly by a web server/CDN, cacheable |
| Consistency | row and image deleted together | must delete the file too |
| Typical use | small apps, avatars, demos | real shops, many/large images |

A common pattern: save the file with `imageFile.transferTo(Path.of("uploads", uuid + ext))`, store only the name in the entity, serve it from a static folder or a download endpoint.

---

## 13. A fixed version (tested)

Changes applied to a copy of Part28, then rebuilt and tested:

```java
// Product.java
@Column(name = "description")          // avoid the SQL keyword DESC
private String desc;
private LocalDate releaseDate;          // no time zone shift
@Lob
@JsonIgnore                             // don't send image bytes in JSON lists
private byte[] imageData;
```

```java
// ProductService.java
public Product addProduct(Product product, MultipartFile imageFile) throws IOException {
    product.setId(0);                                   // always insert, never overwrite
    setImage(product, imageFile);
    return repo.save(product);
}

public Product updateProduct(int id, Product product, MultipartFile imageFile) throws IOException {
    Product existing = repo.findById(id).orElse(null);
    if (existing == null) return null;                  // controller turns this into 404
    product.setId(id);                                  // the URL decides which product
    if (imageFile != null && !imageFile.isEmpty()) setImage(product, imageFile);
    else {                                              // keep the old image
        product.setImageName(existing.getImageName());
        product.setImageType(existing.getImageType());
        product.setImageData(existing.getImageData());
    }
    return repo.save(product);
}

private void setImage(Product p, MultipartFile f) throws IOException {
    p.setImageName(f.getOriginalFilename());
    p.setImageType(f.getContentType());
    p.setImageData(f.getBytes());
}
```

```java
// ProductController.java
@GetMapping("/product/{productId}/image")
public ResponseEntity<byte[]> getImageByProductId(@PathVariable int productId) {
    Product product = service.getProduct(productId);
    if (product == null || product.getImageData() == null) return ResponseEntity.notFound().build();
    return ResponseEntity.ok().contentType(MediaType.valueOf(product.getImageType())).body(product.getImageData());
}

@PutMapping("/product/{id}")
public ResponseEntity<String> updateProduct(@PathVariable int id, @RequestPart Product product,
                                            @RequestPart(required = false) MultipartFile imageFile) {
    try {
        Product updated = service.updateProduct(id, product, imageFile);
        return updated != null ? ResponseEntity.ok("updated")
                               : new ResponseEntity<>("Product not found", HttpStatus.NOT_FOUND);
    } catch (IOException e) {
        return new ResponseEntity<>("Failed to update", HttpStatus.BAD_REQUEST);
    }
}

@GetMapping("/products/search")
public ResponseEntity<List<Product>> searchProducts(@RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) String name) {
    String k = keyword != null ? keyword : (name != null ? name : "");
    return ResponseEntity.ok(service.searchProducts(k));
}
```

Real results:

```
create table product (..., description varchar(255), image_data blob, ..., release_date date, ...)
POST                                   → 201 {"id":1,"name":"Shure Mic",...,"releaseDate":"2024-01-15",...,"imageType":"image/png"}   (no imageData)
PUT /api/product/1 (no id, no image)   → 200 updated   (product 1 changed, image kept)
PUT /api/product/77                    → 404 Product not found   (nothing created)
GET /api/product/1/image               → 200 image/png 70B
GET /api/product/99/image              → 404
GET /api/products/search?name=shure    → [Shure Mic SM7B]
```

Further improvements for a real app: validation (`@Valid` + `@NotBlank`, `@Positive`), a `@RestControllerAdvice` for errors, DTOs instead of exposing the entity, `@Transactional` service methods, and paging for `/products`.

---

## 14. Running the project

Backend (from the Part folder; needs JDK 21+):

```bash
# Linux / macOS
./mvnw spring-boot:run
```
```bat
:: Command Prompt
mvnw spring-boot:run
```
```powershell
# PowerShell
.\mvnw spring-boot:run
```

Frontend in a second terminal: `cd ecom-frontend-3-yt`, `npm install`, `npm run dev`, open `http://localhost:5173`.

API checks without the UI:

```bash
curl http://localhost:8080/api/products
curl -i http://localhost:8080/api/product/99                     # 404
curl -F "product=@mic.json;type=application/json" -F "imageFile=@mic.png" http://localhost:8080/api/product
curl -o out.png http://localhost:8080/api/product/1/image
curl -X DELETE http://localhost:8080/api/product/1
curl "http://localhost:8080/api/products/search?keyword=sony"
```

In Windows PowerShell 5.1 write `curl.exe` (plain `curl` is an alias for `Invoke-WebRequest`). Postman: Body → form-data, a `product` row (type Text, set its content type to `application/json`) and an `imageFile` row (type File).

H2 console (DevTools enables it): `http://localhost:8080/h2-console`, JDBC URL `jdbc:h2:mem:telusko`, user `sa`, empty password. You can see the `image_data` blob there.

> Building on JDK 25 with Lombok: add `-Dlombok.version=1.18.48 -Dmaven.compiler.proc=full` (Boot 3.3's compiler plugin honours it). On JDK 21 nothing extra is needed.

---

## 15. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| Browser: `blocked by CORS policy: No 'Access-Control-Allow-Origin' header` | Frontend on another origin (port 5173) | `@CrossOrigin` or a global `WebMvcConfigurer` CORS mapping |
| Works in Postman, not in browser | CORS is a browser rule | Same as above |
| `415 Unsupported Media Type ... 'application/octet-stream'` | `product` part has no `application/json` type | `Blob([...], {type:"application/json"})`, curl `;type=application/json`, Postman content type |
| `400` · `Required part 'imageFile' is not present` | Update/add without a file | Send the file, or `@RequestPart(required = false)` |
| `400` · `Required request parameter 'keyword'` | Frontend sends `?name=` | Align parameter names |
| `400` on add with a date | Date string format doesn't match (`15-01-2024`) | Send `yyyy-MM-dd`, or `@JsonFormat(pattern=...)` |
| Date one day early (`14-01-2024`) | `java.util.Date` + UTC formatting | `LocalDate`, or `@JsonFormat(timezone="Asia/Kolkata")` |
| `500` + `NullPointerException` on `/image` | Product not found | Check for `null` → 404 |
| PUT creates new products | Path id ignored; id 0/unknown → insert | Use the path id, check existence first |
| `GET /api/products` empty after Part25 | `data.sql` renamed to `data1.sql` | Rename back and use `stock_quantity` |
| `Column "QUANTITY" not found` | Old column name in SQL | `stock_quantity` |
| `MaxUploadSizeExceededException` | Image > 1 MB | `spring.servlet.multipart.max-file-size` |
| `syntax error at or near "desc"` (PostgreSQL/MySQL) | `desc` is an SQL keyword | `@Column(name = "description")` |
| Huge, slow product list | `imageData` Base64 in every product | `@JsonIgnore` on `imageData` |
| `Port 8080 was already in use` | Another app on 8080 | Stop it or `server.port=8081` (then change the React URLs) |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Architecture | React (5173) → REST controller (`/api`) → service → `JpaRepository` → H2 |
| Starters | Web, Data JPA, H2, Lombok, DevTools |
| Model | `@Entity` + Lombok; `BigDecimal` for money; `@GeneratedValue(IDENTITY)`; `desc` is an SQL keyword |
| `data.sql` | Needs `spring.jpa.defer-datasource-initialization=true`; renamed to `data1.sql` in Part25 (no longer loaded) |
| CORS | Browser blocks reading cross-origin responses; origin = scheme+host+port; `@CrossOrigin` adds `Access-Control-Allow-Origin`; preflight `OPTIONS` |
| `ResponseEntity` | Status + headers + body; `new ResponseEntity<>(body, HttpStatus.OK)` or `ResponseEntity.ok(...)`; 404 for missing |
| Dates | `Date` + UTC gave 14-01 instead of 15-01; use `LocalDate` |
| Multipart | `@RequestPart Product product` (JSON part) + `@RequestPart MultipartFile imageFile` |
| `MultipartFile` | `getOriginalFilename`, `getContentType`, `getBytes`; 1 MB default limit |
| Image storage | `@Lob byte[]` → blob; JSON shows Base64 → `@JsonIgnore` |
| Image endpoint | `ResponseEntity<byte[]>` + `contentType(MediaType.valueOf(type))` |
| Update | `save()` with id from JSON: path id ignored; id 0/unknown → new row |
| Delete | Check exists → 200 / 404 |
| Search | JPQL `LOWER(...) LIKE LOWER(CONCAT('%', :keyword, '%'))` over 4 fields; React sends `name`, server expects `keyword` |

---

## Check Yourself

1. Draw the request path from the React app to the database for `GET /api/products`.
<details><summary>Answer</summary>React (axios, origin localhost:5173) → Tomcat :8080 → `DispatcherServlet` → `ProductController.getAllProducts()` (`@RequestMapping("/api")` + `@GetMapping("/products")`) → `ProductService.getAllProducts()` → `ProductRepo.findAll()` (Spring Data JPA/Hibernate) → H2 → list → Jackson JSON → response with CORS header → React renders.</details>

2. Why is `price` a `BigDecimal` and not a `double`?
<details><summary>Answer</summary>Money needs exact decimal arithmetic. `double` is binary floating point (`0.1 + 0.2 = 0.30000000000000004`). `BigDecimal` maps to `numeric(38,2)` and is exact.</details>

3. The entity has a field `desc`. Why does it work on H2 but fail on PostgreSQL, and how do you fix it?
<details><summary>Answer</summary>`DESC` is an SQL keyword (`order by x desc`). Hibernate creates the column unquoted; H2 accepted it, PostgreSQL gives `syntax error at or near "desc"`. Use `@Column(name = "description")` or rename the field.</details>

4. What is an origin, and why are `localhost:5173` and `localhost:8080` different?
<details><summary>Answer</summary>Origin = scheme + host + port. The ports differ, so they're different origins, and the browser's same-origin policy applies.</details>

5. Who enforces CORS, and why does the API work in Postman but not the browser?
<details><summary>Answer</summary>The browser. It hides cross-origin responses unless the server sends `Access-Control-Allow-Origin`. Postman and curl don't enforce CORS. In the test, Part22 returned 200 but no `Access-Control-Allow-Origin` header; Part23 with `@CrossOrigin` returned `Access-Control-Allow-Origin: *`.</details>

6. What is a preflight request, and which requests trigger it?
<details><summary>Answer</summary>An `OPTIONS` request the browser sends first to ask whether the real request is allowed (method, headers). Triggered by non-simple requests: PUT/DELETE, `Content-Type: application/json`, custom headers. Part28 answered with `Access-Control-Allow-Methods: PUT`, `Allow-Headers: content-type`, `Max-Age: 1800`.</details>

7. Give two safer alternatives to a bare `@CrossOrigin`.
<details><summary>Answer</summary>`@CrossOrigin(origins = "http://localhost:5173")`, or a global `WebMvcConfigurer.addCorsMappings` with `addMapping("/api/**").allowedOrigins(...).allowedMethods(...)`.</details>

8. What does `ResponseEntity` add over returning the object, and what did `GET /api/product/99` return in Part24?
<details><summary>Answer</summary>Control of status code and headers as well as the body. `404` with an empty body (from `new ResponseEntity<>(HttpStatus.NOT_FOUND)`), instead of 200 with an empty product.</details>

9. Why did `@JsonFormat(pattern = "dd-MM-yyyy")` print `14-01-2024` for a product released on 15 January, and how do you fix it?
<details><summary>Answer</summary>The `Date` held midnight IST, which is 18:30 UTC the day before, and `@JsonFormat` formats in UTC by default. Add `timezone = "Asia/Kolkata"`, or use `LocalDate`, which has no time zone (fixed version: `"2024-01-15"`).</details>

10. Why does adding a product use `multipart/form-data`, and how is the request built in React and curl?
<details><summary>Answer</summary>It sends JSON data and a binary file together, as separate parts. React: `FormData` with `imageFile` (the file) and `product` (a `Blob` of JSON with type `application/json`). curl: `-F "product=@mic.json;type=application/json" -F "imageFile=@mic.png"`.</details>

11. `@RequestBody` vs `@RequestPart` vs `@RequestParam`?
<details><summary>Answer</summary>`@RequestBody`: the whole body, converted (JSON). `@RequestPart`: one named part of a multipart body, converted by that part's content type (JSON or file). `@RequestParam`: query string or simple form field (also files, but no JSON conversion).</details>

12. Why did the add request fail with 415 when the `product` part had no content type?
<details><summary>Answer</summary>Without a type the part is `application/octet-stream`, and no converter turns that into a `Product`: `HttpMediaTypeNotSupportedException: Content-Type 'application/octet-stream' is not supported`.</details>

13. How are the image bytes stored, and why is it a problem that they appear in the JSON?
<details><summary>Answer</summary>`@Lob byte[] imageData` → a `blob` column. Jackson writes `byte[]` as Base64 (a 4,126-byte SVG became 5,518 chars), so every list call carries every image. `@JsonIgnore` it and serve images via the image endpoint.</details>

14. How does `GET /api/product/{id}/image` make the browser show a picture, and what happened for id 99?
<details><summary>Answer</summary>It returns `ResponseEntity<byte[]>` with `Content-Type` set from the stored type (`image/png`), so the bytes are treated as an image. For id 99, `getProduct` returned null and `product.getImageData()` threw a `NullPointerException`, giving a 500. Check for null and return 404.</details>

15. List the problems found in the lecturer's PUT endpoint.
<details><summary>Answer</summary>The path `{id}` is ignored. A body without an id (0) created a new product. An unknown id (77) created a new product with a generated id (4). The image is required even if unchanged (400 without it). The "Failed to update" branch can't happen because `save` never returns null.</details>

16. Why is it correct that the second `DELETE /api/product/2` returns 404, while in the previous part's app it returned 200?
<details><summary>Answer</summary>Here the controller checks `getProduct(id)` first and returns `404 Product not found`. Spring Data's `deleteById` alone silently ignores missing ids, which is why the Part19 app returned 200.</details>

17. Explain the search query and why `?keyword=PHONE` returned the microphone.
<details><summary>Answer</summary>JPQL compares `LOWER(field) LIKE LOWER(CONCAT('%', :keyword, '%'))` for name, desc, brand and category, joined with OR: a case-insensitive "contains" across four fields. The mic's description "Studio microphone" contains "phone".</details>

18. Why does the React search box get a 400 from the Part28 backend?
<details><summary>Answer</summary>`Navbar.jsx` calls `/api/products/search?name=...`, but the controller has `@RequestParam String keyword`, which is required: `MissingServletRequestParameterException: Required request parameter 'keyword'`. Rename one side, or accept both.</details>

19. After Part25, the app starts with no products. Why, and what happens if you force `data1.sql` to load?
<details><summary>Answer</summary>The lecturer renamed `data.sql` to `data1.sql`, so Spring Boot doesn't run it. Forcing it fails with `Column "QUANTITY" not found`, because the field became `stockQuantity` (`stock_quantity`).</details>

20. Give two reasons a real shop might store images outside the database.
<details><summary>Answer</summary>The database and its backups grow quickly with blobs; files on disk or cloud storage (S3/CDN) can be served and cached directly without going through the API, which scales better. The DB then stores only a file name/URL.</details>
