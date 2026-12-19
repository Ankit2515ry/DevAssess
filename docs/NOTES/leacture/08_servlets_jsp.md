# Servlets and JSP

- **Video:** [starts at 28:39:36](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=103176s)
- **Reference:** [Jakarta Servlet](https://jakarta.ee/specifications/servlet/) and [Tomcat documentation](https://tomcat.apache.org/tomcat-11.0-doc/) (the video lists no source repo for this part)
- **Tested with:** Tomcat 11.0.30, Servlet 6.1, JDK 25 and Maven. The outputs below are real. The Linux install and the IDE steps were not run here.

## 1. Client-Server Architecture

```text
  Client                      Request                     Server
 (browser, app)   ---------------------------------->   (program that
                  <----------------------------------    answers)
                              Response
```

| | Client | Server |
|---|---|---|
| Who | Browser, mobile app, Postman, `curl` | A program on a computer that waits for requests |
| Does | **Asks** | **Answers** |
| Starts the talk | Yes | No, it only replies |

A **server** is a program. The computer it runs on is also called a server. One computer can run many server programs, each on its own port.

| Model | Example |
|---|---|
| 2-tier | Client ↔ server with database |
| **3-tier** | Browser ↔ application server ↔ database. This course builds this |

## 2. Internet, IP Address, DNS and Port

**Internet:** a worldwide network of networks. Computers send each other small packets of data, using the rules of **TCP/IP**.

**IP address:** the address of a computer on a network.

| | Example |
|---|---|
| IPv4 | `142.250.183.14` (4 numbers from 0 to 255) |
| IPv6 | `2404:6800:4009::200e` |
| Your own computer | `127.0.0.1`, also called `localhost` |

**DNS** (Domain Name System) turns a name into an IP address, like a phone book:

```text
google.com  --DNS-->  142.250.183.14
```

Try it: `nslookup google.com` (all terminals), `ipconfig` (Windows) or `ip addr` (Linux) for your own address.

**Port:** a number from 0 to 65535 that picks **which program** on the computer gets the data. The IP address finds the building, the port finds the flat.

| Port | Used by |
|---|---|
| 80 | HTTP |
| 443 | HTTPS |
| 22 | SSH |
| 5432 | PostgreSQL |
| 3306 | MySQL |
| **8080** | **Tomcat** and Spring Boot by default |

Only one program can use a port at a time. A second one fails with "Address already in use".

### A URL, piece by piece

```text
http://localhost:8080/demo/hello?name=Ankit
 |        |       |    |    |       |
protocol host    port  |  servlet  query string (parameters)
                   context path (the web app)
```

For `https://` the port is 443 and for `http://` it is 80 when not written.

## 3. HTTP

**HTTP** (HyperText Transfer Protocol) is the language of the web. The client sends a **request**, the server sends a **response**. Both are text.

**Request** (what the browser sends):

```text
POST /demo/add HTTP/1.1                     <- method, path, version
Host: localhost:8080                        <- headers
Content-Type: application/x-www-form-urlencoded

num1=3&num2=4                               <- body
```

**Response** (what the server sends back, tested):

```text
HTTP/1.1 200                                <- status
Content-Type: text/plain;charset=UTF-8      <- headers

Result is 7                                 <- body
```

### Methods

| Method | Use | Data in | Changes data | Safe to repeat |
|---|---|---|---|---|
| **GET** | Read | URL (`?a=1`) | No | Yes |
| **POST** | Create, send a form | Body | Yes | No |
| PUT | Replace | Body | Yes | Yes |
| PATCH | Change a part | Body | Yes | Not always |
| DELETE | Delete | URL | Yes | Yes |

GET data is visible in the URL, history and logs. **Never send passwords with GET.**

### Status codes

| Group | Meaning | Common ones |
|---|---|---|
| 1xx | Information | rare |
| **2xx** | Success | `200 OK`, `201 Created`, `204 No Content` |
| **3xx** | Go elsewhere | `301` moved permanently, `302` redirect, `304` not modified |
| **4xx** | **Client's mistake** | `400` bad request, `401` not logged in, `403` forbidden, `404` not found, `405` method not allowed |
| **5xx** | **Server's mistake** | `500` internal server error, `503` unavailable |

### Stateless

HTTP **remembers nothing** between requests. The second request does not know about the first. To keep a user logged in, the server needs **sessions or cookies** (section 15).

**HTTPS** is HTTP with encryption (TLS). Everyone in between, such as the Wi-Fi owner, sees only scrambled data.

You can see all of this in the browser: press **F12** → **Network** tab, reload, click a request.

## 4. Web Server, Servlet Container and Application Server

| | Does | Examples |
|---|---|---|
| **Web server** | Sends **static files** | Apache HTTP Server, Nginx |
| **Servlet container** (web container) | Runs **servlets and JSP** | **Tomcat**, Jetty, Undertow |
| **Application server** | Everything in Jakarta EE (servlets, transactions, messaging ...) | WildFly, GlassFish, WebLogic |

Tomcat is a servlet container that can also send static files, so people often call it a web server.

## 5. Static and Dynamic Responses

The lecturer's diagram:

```text
 Browser  --request-->  Web server (Tomcat)  --search-->  Static files
          <--response--        |                          a.html, b.css
                               v
                        Helper application (Java)
                        = Container, runs servlets
```

| | Static | Dynamic |
|---|---|---|
| Content | Same for everyone | **Changes with the request** |
| Made | Written before, stored as a file | Created by code for each request |
| Example | `a.html`, `b.css`, images | "Hello Ankit", your bank balance, search results |
| Needs | Only a web server | A **helper application** |

The web server cannot calculate anything itself, so it passes dynamic requests to a helper. Technologies for dynamic responses:

| Technology | Language |
|---|---|
| **Servlet** | Java |
| **JSP** | Java (HTML with Java) |
| ASP / ASP.NET | Microsoft |
| PHP | PHP |
| CGI | Any. Starts a new program for every request, so it is slow |
| Perl | Perl, often through CGI |
| ColdFusion | CFML |

Servlets are faster than CGI because the servlet object stays in memory and each request runs on a **thread**, not a new process.

## 6. Java EE and Jakarta EE

**Java SE** (Standard Edition) is the Java you learned: language, collections, threads, JDBC.

**Java EE** (Enterprise Edition) adds specifications for server applications: Servlet, JSP, JPA, JMS and more. The container or server implements them.

In 2017 Oracle gave Java EE to the Eclipse Foundation. It is now called **Jakarta EE**, and since Jakarta EE 9 the packages changed:

| Old | New |
|---|---|
| `javax.servlet.*` | `jakarta.servlet.*` |
| `javax.persistence.*` | `jakarta.persistence.*` |

**Match the package to your Tomcat:**

| Tomcat | Servlet | JSP | Package | Java needed |
|---|---|---|---|---|
| 9 | 4.0 | 2.3 | `javax` | 8+ |
| 10.1 | 6.0 | 3.1 | `jakarta` | 11+ |
| **11** | **6.1** | **4.0** | **`jakarta`** | **17+** |

An old `javax` servlet does not work on Tomcat 10 or 11. Usually you get a 404 or `ClassNotFoundException`, because Tomcat does not see it as a servlet. Old tutorials and Stack Overflow answers often use `javax`.

Spring Boot 3 and 4 use `jakarta`.

## 7. Installing Tomcat

You need a JDK and `JAVA_HOME` set (Windows: Environment Variables, the JDK folder without `bin`).

### Windows

1. Download the **64-bit Windows zip** from <https://tomcat.apache.org/download-11.cgi> (Core section).
2. Extract it, for example to `C:\apache-tomcat-11.0.30`.
3. Start and stop it:

| Command Prompt, in `bin` | PowerShell, in `bin` | Linux, in `bin` |
|---|---|---|
| `startup.bat` | `.\startup.bat` | `./startup.sh` |
| `shutdown.bat` | `.\shutdown.bat` | `./shutdown.sh` |
| `catalina.bat run` (log in this window) | `.\catalina.bat run` | `./catalina.sh run` |

4. Open <http://localhost:8080>. The Tomcat page means it works.

The Windows **service installer** makes Tomcat start with Windows. The zip is easier for learning.

### Linux and AWS EC2

```bash
sudo apt install openjdk-21-jdk            # or: sudo dnf install java-21-amazon-corretto
wget https://dlcdn.apache.org/tomcat/tomcat-11/v11.0.30/bin/apache-tomcat-11.0.30.tar.gz
tar xzf apache-tomcat-11.0.30.tar.gz
cd apache-tomcat-11.0.30/bin
./startup.sh
```

On EC2, also open port 8080 in the instance's **security group**. Tomcat moves old versions off the download site, so check the newest version number first.

### Folders

| Folder | Holds |
|---|---|
| `bin` | Start and stop scripts |
| `conf` | Settings. `server.xml` has the port |
| `webapps` | **Your applications**. Copy a `.war` here |
| `logs` | Log files. `catalina.*.log` shows errors |
| `lib` | JARs for all apps, including the servlet API |
| `work` | JSP files translated into Java (section 17) |

**Change the port** in `conf/server.xml`:

```xml
<Connector port="8080" protocol="HTTP/1.1" ... />
```

**Port 8080 in use?** Find the program: `netstat -ano | findstr :8080` (Windows) or `lsof -i :8080` (Linux).

## 8. What a Servlet Is

A **servlet** is a Java class that runs inside a servlet container and **answers HTTP requests**.

```text
Browser -> Tomcat -> finds the servlet for the URL -> calls its method
        <-        <- response written by the servlet
```

### The hierarchy

```text
Servlet (interface): init, service, destroy, getServletConfig, getServletInfo
   ^
GenericServlet (abstract class): any protocol, you write service()
   ^
HttpServlet (abstract class): for HTTP, has doGet, doPost, doPut, doDelete ...
   ^
YourServlet: override doGet or doPost
```

You extend **`HttpServlet`**. Its `service()` reads the HTTP method and calls the matching `doXxx`. This is the **template method** pattern: the parent has the steps, you fill in one part.

### Setting up the project with Maven

Create it with `maven-archetype-webapp` (Maven notes, section 14), then add the API:

```xml
<packaging>war</packaging>

<dependency>
    <groupId>jakarta.servlet</groupId>
    <artifactId>jakarta.servlet-api</artifactId>
    <version>6.1.0</version>
    <scope>provided</scope>
</dependency>
```

**`provided`** means: needed to compile, but Tomcat already has it, so it is not put in the WAR.

Add the folder `src/main/java` yourself, because the archetype does not create it.

```text
demo-web/
├── pom.xml
└── src/main/
    ├── java/com/telusko/HelloServlet.java
    └── webapp/
        ├── index.html            <- public
        └── WEB-INF/
            ├── web.xml           <- optional settings
            └── views/*.jsp       <- hidden from the browser
```

### First servlet

```java
package com.telusko;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;

@WebServlet("/hello")
public class HelloServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException {
        res.setContentType("text/html");
        PrintWriter out = res.getWriter();
        String name = req.getParameter("name");
        out.println("<h1>Hello " + (name == null ? "World" : name) + "</h1>");
    }
}
```

### Running it

```bash
mvn clean package
```

Copy `target/demo.war` (with `<finalName>demo</finalName>`) to Tomcat's `webapps` folder. Tomcat unpacks and starts it.

| URL | Response |
|---|---|
| `http://localhost:8080/demo/hello` | `Hello World` |
| `http://localhost:8080/demo/hello?name=Ankit` | `Hello Ankit` |

`/demo` is the **context path**, from the WAR file's name. A WAR named `ROOT.war` has no context path.

In VS Code, the **Community Server Connectors** extension can start Tomcat and deploy the WAR from the editor. In IntelliJ Ultimate and Eclipse, you add Tomcat as a server in the run settings.

**Writing HTML with `out.println` is ugly** for larger pages. That is why JSP exists (section 17).

## 9. Servlet Lifecycle

The container, not you, creates and controls the servlet:

| Step | Method | How often | Use |
|---|---|---|---|
| 1. Load the class, create the object | constructor | **Once** | |
| 2. Initialise | `init()` | **Once** | Open resources, read settings |
| 3. Handle a request | `service()` → `doGet()` / `doPost()` | **For every request** | Your work |
| 4. Remove | `destroy()` | **Once**, when the app stops | Close resources |

The test servlet printed a line in each method. Three requests, then Tomcat was stopped:

```text
1. constructor
2. init()
3. service() -> doGet() on http-nio-8099-exec-2
3. service() -> doGet() on http-nio-8099-exec-3
3. service() -> doGet() on http-nio-8099-exec-4
4. destroy()
```

Three things to notice:

- The object was created at the **first request**, not at start-up. This is lazy loading. With `<load-on-startup>1</load-on-startup>` (or `loadOnStartup = 1` in the annotation) it is created at start-up.
- There is **one object** for all requests.
- Each request runs on **another thread** (`exec-2`, `exec-3` ...).

### Thread safety

One object and many threads means **instance variables are shared** by all users at the same time:

```java
@WebServlet("/count")
public class CountServlet extends HttpServlet {
    private int count = 0;                       // shared by every request: race condition

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException {
        count++;                                 // not safe
        String user = req.getParameter("user");  // local variable: safe
        res.getWriter().println(user + " " + count);
    }
}
```

You know this race condition from Core Java threads. Keep request data in **local variables**. For a shared counter, use `AtomicInteger`.

Override `init()` without parameters when you need it. If you override `init(ServletConfig)`, call `super.init(config)` first, or `getServletConfig()` returns `null`.

## 10. Mapping a URL to a Servlet

### With an annotation (Servlet 3.0, 2009, and later)

```java
@WebServlet("/hello")
```

```java
@WebServlet(urlPatterns = {"/add", "/sum"}, loadOnStartup = 1)
```

### With web.xml

Older projects and the lecturer's first examples use `WEB-INF/web.xml`, called the **deployment descriptor**:

```xml
<servlet>
    <servlet-name>add</servlet-name>
    <servlet-class>com.telusko.AddServlet</servlet-class>
</servlet>
<servlet-mapping>
    <servlet-name>add</servlet-name>
    <url-pattern>/add</url-pattern>
</servlet-mapping>
```

The two parts are joined by the same `servlet-name`. For Tomcat 11 the file starts with:

```xml
<web-app xmlns="https://jakarta.ee/xml/ns/jakartaee"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="https://jakarta.ee/xml/ns/jakartaee https://jakarta.ee/xml/ns/jakartaee/web-app_6_1.xsd"
         version="6.1">
```

The file from `maven-archetype-webapp` 1.0 uses an old 2.3 header. Replace it, or features such as EL in JSP may not work.

### URL patterns

| Pattern | Matches |
|---|---|
| `/hello` | Exactly `/hello` |
| `/api/*` | Everything under `/api/` |
| `*.do` | Everything ending with `.do` |
| `/` | Everything not matched otherwise (the default servlet) |

Two servlets with the same pattern stop the app from starting.

## 11. Request and Response

### Reading data from the request

| Method | Gives |
|---|---|
| `getParameter("name")` | One value from the form or URL, as a `String`, or `null` |
| `getParameterValues("hobby")` | All values, for checkboxes |
| `getHeader("User-Agent")` | A header |
| `getMethod()` | `GET`, `POST` ... |
| `getRequestURI()` | `/demo/hello` |
| `getSession()` | The user's session |
| `getCookies()` | Cookies, or `null` |

### Writing the response

| Method | Use |
|---|---|
| `setContentType("text/html")` | What you send. Call it **before** `getWriter()` |
| `getWriter()` | A `PrintWriter` for text |
| `setStatus(201)` | Status code |
| `sendError(404, "msg")` | Error page |
| `setHeader(name, value)` | A header |
| `sendRedirect(url)` | Section 12 |

### A form and doPost (the lecturer's add example)

`index.html`:

```html
<form action="add" method="post">
    Enter 1st number: <input type="text" name="num1"><br>
    Enter 2nd number: <input type="text" name="num2"><br>
    <input type="submit" value="Add">
</form>
```

```java
@WebServlet("/add")
public class AddServlet extends HttpServlet {
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse res) throws IOException {
        int num1 = Integer.parseInt(req.getParameter("num1"));
        int num2 = Integer.parseInt(req.getParameter("num2"));
        res.getWriter().println("Result is " + (num1 + num2));
    }
}
```

```text
Result is 7
```

The `name` of each input is the key for `getParameter`. `action="add"` has no `/`, so it is relative to the page: `/demo/add`.

| Request | Result |
|---|---|
| POST with both numbers | `200`, `Result is 7` |
| **GET** to this servlet | **`405`**: `HTTP method GET is not supported by this URL` |
| POST without `num2` | **`500`**: `NumberFormatException: Cannot parse null string` |

A 405 means the method in the form does not match the method you overrode. Override both or call one from the other. Check parameters for `null` and send `400` instead of letting the app crash with 500.

## 12. Forward and Redirect

Sometimes one servlet passes the work on.

**Forward** (`RequestDispatcher`) happens **inside the server**. The browser does not know:

```java
req.setAttribute("k", 5);
req.getRequestDispatcher("/square").forward(req, res);
```

**Redirect** tells the **browser** to make a **new request**:

```java
res.sendRedirect("square?k=5");
```

```text
HTTP/1.1 302
Location: square?k=5
```

| | Forward | Redirect |
|---|---|---|
| Requests | 1 | **2** |
| URL in the browser | Stays the same | Changes |
| Request attributes | **Kept** | Lost, use a parameter or the session |
| Target | Only inside the same app | Any URL, also other sites |
| Use for | Showing a JSP after work | After a POST, so reload does not submit again |

Tested: the forward gave `square=25 via attribute`, the redirect `square=25 via parameter`.

**Post/Redirect/Get:** after a form POST, redirect to a GET page. Otherwise pressing F5 sends the form again, for example a second payment.

## 13. Three Scopes for Data

Objects can be stored as **attributes** with `setAttribute(name, value)` and read with `getAttribute(name)`:

| Scope | Object | Lives | Shared with |
|---|---|---|---|
| Request | `HttpServletRequest` | One request (and its forwards) | Nobody else |
| **Session** | `HttpSession` | Until logout or timeout | The same user |
| Application | `ServletContext` | While the app runs | **All users** |

`getAttribute` returns `Object`, so you need a cast. Parameters (from the user, always `String`) and attributes (from your code, any object) are different things.

## 14. ServletConfig and ServletContext

| | `ServletConfig` | `ServletContext` |
|---|---|---|
| How many | One for each servlet | One for the whole app |
| Get it with | `getServletConfig()` | `getServletContext()` |
| Settings from | `<init-param>` or `@WebInitParam` | `<context-param>` in `web.xml` |

```xml
<context-param>
    <param-name>company</param-name>
    <param-value>Telusko</param-value>
</context-param>
```

```java
String company = getServletContext().getInitParameter("company");
```

Tested output: `Hi / Telusko / server=Apache Tomcat/11.0.30 / servlet 6.1`. The last two came from `getServerInfo()` and `getMajorVersion()`.

## 15. Session Management

HTTP is stateless, so the server must recognise users another way.

| Technique | How |
|---|---|
| **Cookies** | Small key and value that the browser saves and sends back with every request |
| **HttpSession** | Data stays on the server. The browser only keeps an ID, in the cookie `JSESSIONID` |
| URL rewriting | The ID in the URL: `;jsessionid=...`. Used when cookies are off |
| Hidden form fields | `<input type="hidden">` |

### HttpSession

```java
HttpSession session = req.getSession();          // create if missing
session.setAttribute("user", "Navin");
```

```java
HttpSession session = req.getSession(false);     // null if there is none
String user = session == null ? null : (String) session.getAttribute("user");
```

Tested:

```text
Set-Cookie: JSESSIONID=767DD233CF30FF109FF5B0A4A545C8B0; Path=/demo; HttpOnly
with the cookie:     user=Navin
without the cookie:  user=null
```

| Method | Use |
|---|---|
| `invalidate()` | Log out: delete the session |
| `setMaxInactiveInterval(1800)` | Timeout in seconds. Tomcat's default is 30 minutes |
| `removeAttribute(name)` | Remove one value |

### Cookies

```java
Cookie c = new Cookie("theme", "dark");
c.setMaxAge(60 * 60);        // seconds. Without it, deleted when the browser closes
c.setHttpOnly(true);         // JavaScript cannot read it
res.addCookie(c);
```

```text
Set-Cookie: theme=dark; Expires=...; Max-Age=3600; HttpOnly
```

To read it, loop over `req.getCookies()`. It returns `null`, not an empty array, when there are none. To delete a cookie, send it again with `setMaxAge(0)`.

| | Cookie | Session |
|---|---|---|
| Data is stored | In the browser | On the server |
| Size | About 4 KB | No fixed limit |
| User can change it | **Yes** | No |
| Use for | Preferences | Login state, cart |

Never trust a cookie value for security decisions. Spring Security and JWT, later in the course, build on these ideas.

## 16. Filters and Listeners

### Filter

Runs **before and after** servlets, for many URLs. Used for logging, login checks, encoding, CORS.

```java
@WebFilter("/*")
public class LogFilter implements Filter {
    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        long start = System.currentTimeMillis();
        System.out.println("filter before " + ((HttpServletRequest) req).getRequestURI());
        chain.doFilter(req, res);                       // go on to the servlet
        System.out.println("filter after " + (System.currentTimeMillis() - start) + " ms");
    }
}
```

```text
filter before /demo/hello
3. service() -> doGet() on http-nio-8099-exec-3
filter after 0 ms
```

Without `chain.doFilter`, the request stops in the filter. A login filter uses this to block users. Spring Security is a chain of filters.

### Listener

Reacts to events, for example when the app starts:

```java
@WebListener
public class AppListener implements ServletContextListener {
    @Override
    public void contextInitialized(ServletContextEvent e) { System.out.println("app started"); }

    @Override
    public void contextDestroyed(ServletContextEvent e) { System.out.println("app stopped"); }
}
```

Other listeners: `HttpSessionListener` (session created or destroyed), `ServletRequestListener`.

## 17. JSP

**JSP** (Jakarta Server Pages, formerly JavaServer Pages) is HTML with Java inside. It is easier for pages than `out.println`.

| Servlet | JSP |
|---|---|
| Java with HTML in strings | HTML with Java inside |
| Good for logic, the **controller** | Good for showing data, the **view** |

### A JSP is a servlet

Tomcat **translates** the JSP into a Java servlet, compiles it, and runs it:

```text
scriptlet.jsp  --translate-->  scriptlet_jsp.java  --compile-->  scriptlet_jsp.class  --> runs like a servlet
```

The file Tomcat made is in `work/Catalina/localhost/demo/org/apache/jsp/`:

```java
public final class scriptlet_jsp extends org.apache.jasper.runtime.HttpJspBase {
    int visits = 0;                          // from <%! %>
    public void _jspService(HttpServletRequest request, HttpServletResponse response) {
        ...
        visits++;                            // from <% %>
```

| JSP lifecycle | Same as servlet |
|---|---|
| Translate and compile | Only the first time, and after the JSP changes |
| `jspInit()` | `init()` |
| `_jspService()` | `service()`. You do not override it |
| `jspDestroy()` | `destroy()` |

So the first request to a JSP is slower. A syntax error shows up only at that first request.

### JSP elements

```jsp
<%@ page import="java.time.LocalDate" contentType="text/html" %>
<%! int visits = 0; %>
<html>
<body>
<% visits++;
   int num1 = Integer.parseInt(request.getParameter("num1"));
   int num2 = Integer.parseInt(request.getParameter("num2")); %>
Result is <%= num1 + num2 %>
Visits: <%= visits %>
<%-- this comment is not sent to the browser --%>
<!-- this HTML comment is sent -->
</body>
</html>
```

| Element | Syntax | Goes into the servlet as |
|---|---|---|
| **Directive** | `<%@ ... %>` | Settings for the page |
| **Declaration** | `<%! ... %>` | Instance variables and methods (shared by all users!) |
| **Scriptlet** | `<% ... %>` | Code inside `_jspService` |
| **Expression** | `<%= ... %>` | `out.print(...)`. No `;` |
| JSP comment | `<%-- --%>` | Removed |

With `?num1=3&num2=4`: `Result is 7`, `Visits: 1`. The next request showed `Visits: 2`, because the declaration is one variable for everyone.

| Directive | Example |
|---|---|
| `page` | `<%@ page import="java.util.*" contentType="text/html" %>` |
| `include` | `<%@ include file="header.jsp" %>` (copied in when translating) |
| `taglib` | `<%@ taglib prefix="c" uri="jakarta.tags.core" %>` |

### Implicit objects

Ready to use in scriptlets, without declaring them:

| Object | Type |
|---|---|
| `request` | `HttpServletRequest` |
| `response` | `HttpServletResponse` |
| `out` | `JspWriter` |
| `session` | `HttpSession` |
| `application` | `ServletContext` |
| `config` | `ServletConfig` |
| `pageContext` | `PageContext` |
| `page` | the servlet itself (`this`) |
| `exception` | Only in pages with `isErrorPage="true"` |

**Scriptlets are old style.** Java code in HTML is hard to read and test. Modern JSP uses **EL and JSTL** instead.

## 18. EL and JSTL

**EL** (Expression Language) reads data with `${ }`:

| EL | Means |
|---|---|
| `${student.sname}` | `student.sname()` for a record, or `getSname()` for a class |
| `${param.name}` | `request.getParameter("name")` |
| `${sessionScope.user}` | Session attribute |
| `${student.marks >= 70 ? "Distinction" : "Pass"}` | Operators work |
| `${empty list}` | `null` or empty |

EL searches attributes in page, request, session and application scope, in that order.

**JSTL** (Jakarta Standard Tag Library) gives tags for loops and conditions. Tomcat does not include it, so add it to `pom.xml`:

```xml
<dependency>
    <groupId>jakarta.servlet.jsp.jstl</groupId>
    <artifactId>jakarta.servlet.jsp.jstl-api</artifactId>
    <version>3.0.2</version>
</dependency>
<dependency>
    <groupId>org.glassfish.web</groupId>
    <artifactId>jakarta.servlet.jsp.jstl</artifactId>
    <version>3.0.1</version>
</dependency>
```

```jsp
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<p>${student.sname} has ${student.marks} marks</p>
<ul>
<c:forEach var="s" items="${students}">
    <li>${s.sid}: <c:out value="${s.sname}"/></li>
</c:forEach>
</ul>
<c:if test="${empty students}">No students</c:if>
```

```text
Navin has 78 marks
  2: Kiran
  3: Harsh
```

| Tag | Use |
|---|---|
| `<c:forEach>` | Loop |
| `<c:if>` | Condition |
| `<c:choose>`, `<c:when>`, `<c:otherwise>` | if, else if, else |
| `<c:out>` | Print **safely** |
| `<c:set>` | Set a variable |
| `<c:url>` | Build a URL with the context path |

The old URI `http://java.sun.com/jsp/jstl/core` still works, but `jakarta.tags.core` is the new name.

### XSS: always escape user input

The parameter `x=<b>hi</b>` was printed both ways:

```text
Escaped: &lt;b&gt;hi&lt;/b&gt;    <- <c:out>: shown as text
Raw: <b>hi</b>                    <- ${param.x}: becomes real HTML
```

With `${}` the user can put **their own HTML and JavaScript** into your page, which then runs in other users' browsers. This is called **XSS** (cross-site scripting). Use `<c:out>` for anything that comes from users.

## 19. MVC with Servlets and JSP

Each part has one job:

```text
 Browser --> Controller (Servlet) --> Model (Java objects, DAO, JDBC) --> Database
                  |
                  | forward with attributes
                  v
             View (JSP) --> HTML --> Browser
```

| Part | Is | Does |
|---|---|---|
| **Model** | `Student`, `StudentDao` | Data and business logic |
| **View** | `student.jsp` | Shows data, no logic |
| **Controller** | `StudentServlet` | Reads the request, calls the model, chooses the view |

```java
@WebServlet("/student")
public class StudentServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse res)
            throws ServletException, IOException {
        req.setAttribute("student", new Student(1, "Navin", 78));
        req.getRequestDispatcher("/WEB-INF/views/student.jsp").forward(req, res);
    }
}
```

**Put views in `WEB-INF`.** The browser cannot open them directly (tested: `404`), so every request must go through the controller. A forward from inside the app can still reach them.

With the `StudentDao` from the JDBC notes, the controller can load real data. Spring MVC is this same pattern, with Spring's `DispatcherServlet` as the one controller in front of everything.

## 20. Error Pages

Without settings, Tomcat shows its own error page, **with your stack trace**. Users should not see that. Set your own pages in `web.xml`:

```xml
<error-page>
    <error-code>404</error-code>
    <location>/notfound.jsp</location>
</error-page>
<error-page>
    <exception-type>java.lang.Exception</exception-type>
    <location>/error.jsp</location>
</error-page>
```

Tested: an unknown URL showed `Sorry, page not found` from `notfound.jsp`.

| Problem | Reason |
|---|---|
| 404 for your servlet | Wrong URL or context path, or a `javax` servlet on Tomcat 10+ |
| 405 | `doGet` or `doPost` is missing for the method used |
| 500 | Exception in your code. Read `logs/catalina.*.log` or the console |
| `package jakarta.servlet does not exist` when compiling | `jakarta.servlet-api` is missing in `pom.xml` |
| JSP shows `${...}` as text | Old `web.xml` header, see section 10 |
| `Address already in use` | Port 8080 is taken |
| Changes are not visible | Build and deploy the WAR again. JSP changes may need a browser reload |

## 21. From Here to Spring Boot

Spring Boot **contains Tomcat**. The Spring Boot JAR in the Maven notes printed `Tomcat started on port 8080`. You do not install Tomcat or deploy a WAR: `java -jar` starts everything.

| Here | Later in Spring |
|---|---|
| `HttpServlet` with `doGet` | `@GetMapping` method in a `@Controller` |
| `web.xml` or `@WebServlet` | Annotations, Spring does the mapping |
| `getParameter` + `parseInt` | `@RequestParam int num1` |
| JSP view | JSP or Thymeleaf; for REST, JSON |
| `Filter` | Spring Security filter chain |
| `HttpSession` | Same object, or JWT tokens |

Knowing servlets helps you understand what Spring does underneath, and read error messages from it.

## Quick Revision

| Term | One line |
|---|---|
| Client / server | Asks / answers |
| IP address / port | Which computer / which program on it |
| DNS | Turns a name into an IP address |
| HTTP | Request and response protocol of the web, stateless |
| GET / POST | Read, data in the URL / send data in the body |
| 404 / 405 / 500 | Not found / wrong method / error in the server code |
| Static / dynamic response | Same file for all / created for each request |
| Servlet container | Runs servlets: Tomcat |
| Jakarta EE | New name of Java EE, packages `jakarta.*` |
| Servlet | Java class that answers HTTP requests |
| `HttpServlet` | Base class with `doGet`, `doPost` ... |
| Lifecycle | Constructor and `init()` once, `service()` per request, `destroy()` once |
| One instance, many threads | Instance variables are shared: not thread safe |
| `web.xml` | Deployment descriptor, optional with annotations |
| Context path | `/demo`, the app's part of the URL |
| Forward / redirect | Inside the server, one request / browser makes a new request |
| Session | Server-side data for one user, ID in `JSESSIONID` |
| Cookie | Small data stored in the browser |
| Filter | Runs before and after servlets |
| JSP | HTML with Java, translated into a servlet |
| EL / JSTL | `${}` to read data / tags for loops and conditions |
| MVC | Model data, view JSP, controller servlet |

## Check Yourself

1. What does a port number choose?
2. What does DNS do?
3. Name the parts of `http://localhost:8080/demo/hello?name=Ankit`.
4. Why should a password not be sent with GET?
5. What is the difference between 4xx and 5xx?
6. What does "HTTP is stateless" mean?
7. What is the difference between a static and a dynamic response?
8. Why does a servlet not work on Tomcat 11 if it imports `javax.servlet`?
9. Why is the servlet API dependency `provided`?
10. Name the lifecycle methods and how often each runs.
11. How many servlet objects does Tomcat create for 1000 requests?
12. Why are instance variables in a servlet dangerous?
13. You get 405 when submitting a form. Why?
14. What is the difference between forward and redirect?
15. Where is session data stored, and how does the server know the user?
16. Why should a session ID cookie be `HttpOnly`?
17. What does `chain.doFilter` do?
18. What happens to a JSP before it runs?
19. Why is a variable in `<%! %>` shared by all users?
20. Why use `<c:out>` instead of `${param.x}`?
21. Why put JSP files in `WEB-INF`?

<details>
<summary>Answers</summary>

1. Which program on the computer receives the data.
2. It turns a domain name into an IP address.
3. Protocol `http`, host `localhost`, port `8080`, context path `/demo`, servlet path `/hello`, query string `name=Ankit`.
4. It is visible in the URL, browser history and server logs.
5. 4xx is a mistake of the client, 5xx a problem in the server.
6. Each request is independent. The server remembers nothing unless you use sessions or cookies.
7. Static is the same stored file for everyone. Dynamic is created by code for each request.
8. Tomcat 10 and 11 use `jakarta.servlet`, so they do not recognise it as a servlet.
9. Tomcat already has it. It is needed only to compile.
10. Constructor and `init()` once, `service()` for every request, `destroy()` once at the end.
11. One. Each request runs on its own thread.
12. All threads share them, so parallel requests cause race conditions.
13. The servlet has no method for the form's method, for example `doPost` is missing.
14. Forward stays in the server with one request and keeps attributes. Redirect makes the browser send a new request.
15. On the server. The browser sends the ID in the `JSESSIONID` cookie.
16. So that JavaScript, for example from an XSS attack, cannot read it.
17. It passes the request on to the next filter or the servlet.
18. Tomcat translates it into a servlet's Java code and compiles it.
19. It becomes an instance variable of the one servlet object.
20. `<c:out>` escapes HTML, which prevents XSS.
21. The browser cannot open them directly, so requests must go through the controller.

</details>
