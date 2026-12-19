# Spring Framework

- **Video:** [starts at 35:44:49](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=128689s)
- **Lecturer's code:** [navinreddy20/spring6yt](https://github.com/navinreddy20/spring6yt):

| Project | Covers |
|---|---|
| `Part05-What Is Spring Boot` | First Spring Boot app (Initializr, `@SpringBootApplication`, a `@RestController` saying hello) |
| `Part06-Dependency Injection using Spring Boot` | `@Component`, `ApplicationContext`, `getBean` |
| `Part07-Autowire using Spring Boot` | `@Autowired` (field/constructor/setter), interface `Computer`, `@Qualifier` |
| `Part08-Spring without Boot` | Plain Spring: `spring-context` dependency, `ClassPathXmlApplicationContext`, `spring.xml` |
| `Part09-Spring XML Config` | `<bean id class>`, objects created when the container starts |
| `Part10-Constructor and Setter Injection in Spring` | `<property>`, `<constructor-arg>`, `ref`, `value`, `index` |
| `Part11-Autowire in Spring` | `autowire="byType"/"byName"`, `primary="true"` |

- **Tested here with:** JDK 25. The lecturer's Boot projects use Spring Boot 3.3.2 and his plain-Spring projects use `spring-context 6.1.6`; both ran unchanged. An extra project uses the current **Spring Framework 7.1.1** for Java-based config, annotation config, the bean lifecycle and circular dependencies (sections 16–20). Every output below is from a real run.

---

## 1. What a framework is, and what Spring is

- **Library**: *you* call its code (`Math.max`, Jackson's `ObjectMapper`). You're in control.
- **Framework**: *it* calls *your* code. You fill in the pieces (a servlet's `doGet`, a JUnit `@Test` method) and the framework decides when to run them. This "who's in control" switch is **Inversion of Control** (section 5).

**Spring** is the most used Java framework for backend applications. At its centre is an **IoC container**: you describe your objects ("beans") and how they depend on each other, and Spring **creates them, connects them, and manages their lifecycle**. On top of that core, Spring offers modules for web, data access, transactions, security, messaging and more.

| Year | Version | What it brought |
|---|---|---|
| 2002–2004 | Spring 1.0 | Rod Johnson's book *Expert One-on-One J2EE*; lightweight alternative to heavy EJB; XML configuration |
| 2007 | 2.5 | Annotations: `@Autowired`, `@Component`, `@Controller` |
| 2009 | 3.0 | Java-based configuration (`@Configuration`, `@Bean`), REST support |
| 2013 | 4.0 | Java 8, `@RestController`, WebSocket |
| 2017 | 5.0 | Reactive web (WebFlux), Kotlin |
| 2022 | **6.0** | Java 17 minimum, **`javax` → `jakarta`**, AOT/native images (lecturer: 6.1.6) |
| 2025 | **7.0** | Jakarta EE 11, API versioning, null-safety with JSpecify (current: 7.1.x) |

**Spring Boot** (2014) sits on top of Spring Framework and removes most of the setup (section 7):

| Spring Boot | Spring Framework | Java |
|---|---|---|
| 2.x | 5.x | 8+ (`javax`) |
| 3.x | 6.x | 17+ (`jakarta`) (lecturer: 3.3.2) |
| 4.x | 7.x | 17+ (Initializr today: 4.2.1) |

### The Spring ecosystem

```
                         Your application
   ┌───────────────────────────────────────────────────────────┐
   │ Spring Boot  (auto-configuration, starters, embedded server)│
   ├───────────────────────────────────────────────────────────┤
   │ Spring projects: Data (JPA, MongoDB), Security, Cloud,     │
   │ Batch, Kafka, AI, Session, ...                             │
   ├───────────────────────────────────────────────────────────┤
   │ Spring Framework modules                                    │
   │  Core container: beans, core, context, expression (SpEL)    │
   │  AOP, Aspects                                               │
   │  Data access: JDBC (JdbcTemplate), ORM, transactions (tx)   │
   │  Web: Spring MVC (servlets), WebFlux (reactive)             │
   │  Test                                                       │
   └───────────────────────────────────────────────────────────┘
                         JVM (Java 17+)
```

This course follows that order: core container (this part) → Spring Boot web/REST → Spring JDBC → Spring Data JPA → Spring Security → JWT/OAuth2 → Spring AI, Kafka, microservices.

---

## 2. IDEs for Java and Spring

An **IDE** (Integrated Development Environment) combines editor, compiler, runner, debugger, build-tool integration (Maven/Gradle), Git and refactoring in one program.

| IDE | Cost | Spring support | Notes |
|---|---|---|---|
| **IntelliJ IDEA** (JetBrains) | Free edition + paid **Ultimate** | Full Spring tooling (Initializr wizard, bean navigation, `application.properties` autocomplete, endpoints view) is an **Ultimate** feature; the free edition still opens, builds and runs Spring projects | **The lecturer's IDE** (the repo has `.idea` folders; JDK named `corretto-21`). Free licences for students |
| **VS Code** (Microsoft) | Free | With extensions (below) | Light, popular; what you use |
| **Eclipse IDE** + **Spring Tools** (formerly STS, Spring Tool Suite) | Free | Good | Classic choice in companies |
| Apache NetBeans | Free | Basic | |

**VS Code setup for Java + Spring:**

1. Install a JDK (you have JDK 25) and set `JAVA_HOME` (optional; VS Code can find JDKs itself).
2. Extensions:
   - **Extension Pack for Java** (Microsoft): language support (Red Hat), debugger, test runner, Maven and Gradle support, project manager.
   - **Spring Boot Extension Pack** (Spring team, Broadcom): Spring Boot Tools (property autocomplete, bean hints), **Spring Initializr Java Support** (`Ctrl+Shift+P` → *Spring Initializr: Create a Maven Project*), Spring Boot Dashboard (start/stop apps).
3. Open the **project folder** (the one with `pom.xml`); wait for "Java: Ready" in the status bar.
4. Run: the **Run | Debug** links above `main`, or `F5`.

**IntelliJ IDEA basics:** *File → New → Project* (Maven/Gradle or Spring Boot/Initializr in Ultimate), *File → Open* the folder with `pom.xml`, Maven tool window (right side) for `clean`, `package`, reload. Project JDK: *File → Project Structure → SDK*.

Handy shortcuts (Windows/Linux):

| Action | IntelliJ IDEA | VS Code |
|---|---|---|
| Find anything | `Shift` `Shift` | `Ctrl+P` (files), `Ctrl+Shift+P` (commands) |
| Generate constructor/getters/setters | `Alt+Insert` | Right-click → *Source Action...* |
| Quick fix / import | `Alt+Enter` | `Ctrl+.` |
| Run | `Shift+F10` | `Ctrl+F5` |
| Debug | `Shift+F9` | `F5` |
| Rename everywhere | `Shift+F6` | `F2` |
| Go to definition | `Ctrl+B` / `Ctrl+Click` | `F12` / `Ctrl+Click` |
| Format code | `Ctrl+Alt+L` | `Shift+Alt+F` |
| Comment line | `Ctrl+/` | `Ctrl+/` |

Debugging (both IDEs): click left of a line number to set a **breakpoint** → Debug → step over (`F8` IntelliJ / `F10` VS Code), step into (`F7` / `F11`), watch variables. Very useful to see when Spring calls your constructors.

---

## 3. The problem Spring solves: who creates the objects?

Plain Java: **you** create every object with `new`, and each class creates the objects it needs.

```java
class Laptop {
    void compile() { System.out.println("Compiling"); }
}

class Dev {
    private Laptop laptop = new Laptop();      // Dev creates its own dependency
    void build() {
        System.out.println("working on Awesome Project");
        laptop.compile();
    }
}

public class Main {
    public static void main(String[] args) {
        Dev dev = new Dev();
        dev.build();
    }
}
```

Problems once the program grows:

| Problem | Example |
|---|---|
| **Tight coupling** | `Dev` is welded to `Laptop`. To use a `Desktop`, you must edit `Dev`'s source |
| Hard to test | In a JUnit test you can't give `Dev` a fake `Laptop` |
| Wiring code everywhere | In a real app: controller needs a service, which needs a repository, which needs a `DataSource`, which needs a URL and password… someone must build all of that in the right order |
| Duplicate objects | Every class doing `new Repository()` creates its own copy, its own connection pool… |
| Lifecycle by hand | Opening/closing resources, startup and shutdown order |

### Object lifecycle in plain Java (the "object cycle")

```
 class loaded ─► new Laptop() ─► constructor runs ─► object used via references
       ─► no more references (unreachable) ─► garbage collector frees memory (at some unknown time)
```

You control **creation** (`new`); the JVM controls **destruction** (GC). There's no reliable "on start" / "on shutdown" hook per object (`finalize()` is deprecated for removal).

With Spring, the **container** controls the whole life of a bean, from creation through injection and init callbacks to destroy callbacks when the app shuts down (section 19).

C++ comparison: in C++ you control both ends (`new`/`delete`, or constructor/destructor for stack objects, RAII). In Java you only control creation; Spring adds controlled creation **and** destruction for the objects it manages.

---

## 4. Loose coupling with an interface (the lecturer's `Computer`)

The first fix doesn't need Spring: depend on an **interface**, not a concrete class.

```java
public interface Computer {
    void compile();
}

public class Laptop implements Computer {
    public void compile() { System.out.println("Compiling with 404 bugs"); }
}

public class Desktop implements Computer {
    public void compile() { System.out.println("Compiling with 404 bugs but faster"); }
}

public class Dev {
    private Computer comp;                          // any Computer will do
    public Dev(Computer comp) { this.comp = comp; } // someone else GIVES it to Dev
    public void build() {
        comp.compile();
        System.out.println("working on Awesome Project");
    }
}

// someone outside decides:
Dev dev = new Dev(new Desktop());
```

`Dev` no longer creates its dependency; it **receives** it. That is **dependency injection** done by hand. Spring automates the "someone outside" part.

---

## 5. Inversion of Control (IoC)

**IoC** is a principle: **the control of creating objects and wiring them together is moved ("inverted") from your code to a framework/container.**

| Without IoC | With IoC |
|---|---|
| Your code calls `new Laptop()` | The container creates `Laptop` |
| `Dev` finds/creates its dependencies | The container gives `Dev` its dependencies |
| Your `main` controls the flow | The framework controls the flow and calls your code |

Nickname: the **Hollywood Principle**, "Don't call us, we'll call you."

Other examples of IoC you've already met:
- **Servlets**: you never call `doGet`; Tomcat does.
- **JUnit**: you never call your `@Test` methods; the JUnit engine does.
- **Event listeners**: a button calls your `onClick`.

### The Spring IoC container

```
   Configuration metadata                 Your classes (POJOs)
   (XML / @Configuration / @Component)    Dev, Laptop, Desktop
                 │                                 │
                 └──────────────┬──────────────────┘
                                ▼
                    Spring IoC container
                  (ApplicationContext)
                     reads metadata,
                     creates beans,
                     injects dependencies,
                     calls lifecycle methods
                                │
                                ▼
               Ready-to-use objects ("beans")
               context.getBean(Dev.class)
```

- **Bean**: an object created and managed by the Spring container. A class becomes a bean via XML (`<bean>`), `@Bean` or `@Component`.
- **`BeanFactory`** (`org.springframework.beans.factory`, since Spring 1.0): the basic container interface. Creates beans **lazily** (on first `getBean`).
- **`ApplicationContext`** (`org.springframework.context`, since 1.0): extends `BeanFactory` and adds events, internationalisation (messages), resource loading, environment/profiles, and **creates singleton beans eagerly at startup**. This is what you use.

| Implementation | Configuration from |
|---|---|
| `ClassPathXmlApplicationContext("spring.xml")` | XML file on the classpath (Part08–11) |
| `FileSystemXmlApplicationContext("C:/.../spring.xml")` | XML file path |
| `AnnotationConfigApplicationContext(AppConfig.class)` | `@Configuration` class / package scan (sections 16–17) |
| `SpringApplication.run(...)` in Spring Boot | Creates the right context for you (e.g. a servlet web context with embedded Tomcat) |

Useful `ApplicationContext` methods: `getBean(Class)`, `getBean(String name)`, `getBean(String name, Class)`, `getBeanDefinitionNames()`, `getBeanDefinitionCount()`, `containsBean(String)`, `getBeansOfType(Class)`, and on `ConfigurableApplicationContext`: `close()`.

---

## 6. Dependency Injection (DI)

**DI** is the main technique Spring uses to implement IoC: **an object's dependencies are given to it (injected) from outside, instead of the object creating them.**

- **Dependency**: an object another object needs (`Dev` needs a `Computer`).
- **Injection**: passing it in, through a constructor, a setter, or directly into a field.

| Type | How | Spring (annotations) | Spring (XML) |
|---|---|---|---|
| **Constructor injection** | `public Dev(Computer comp)` | Just the constructor (Spring 4.3+ autowires a single constructor automatically) | `<constructor-arg ref="..."/>` |
| **Setter injection** | `public void setComp(Computer comp)` | `@Autowired` on the setter | `<property name="comp" ref="..."/>` |
| **Field injection** | `@Autowired private Computer comp;` | `@Autowired` on the field (uses reflection) | n/a |

| | Constructor | Setter | Field |
|---|---|---|---|
| Can be `final` | ✔ | ✘ | ✘ |
| Object never half-built (dependency missing) | ✔ | ✘ | ✘ |
| Easy to unit-test without Spring (`new Dev(fake)`) | ✔ | ✔ | ✘ (needs reflection/Spring) |
| Optional dependencies | awkward | ✔ good fit | ✔ |
| Shows "too many dependencies" (long constructor) | ✔ | ✘ | ✘ |
| Recommended | **Yes (default choice)** | For optional deps | Quick demos (lecturer uses it) |

**IoC vs DI in one line:** IoC is the *idea* (the container is in charge of objects); DI is *how* the container hands dependencies to your objects.

C++/CP analogy: passing a comparator into `sort(v.begin(), v.end(), cmp)` instead of hard-coding the comparison inside `sort` is the same idea: the caller injects behaviour, `sort` doesn't decide it.

---

## 7. Spring vs Spring Boot

Plain Spring (sections 12–17) works, but in a real project you would also have to: choose compatible versions of many libraries, configure a `DataSource`, Jackson, a `DispatcherServlet`, an external Tomcat, logging, and deploy a WAR. Spring Boot does that for you.

| Spring Boot feature | What it means |
|---|---|
| **Starters** | One dependency per feature, with compatible versions: `spring-boot-starter-web`(mvc), `-data-jpa`, `-security`, `-test` |
| **Auto-configuration** | Sees what's on the classpath and configures it (Jackson on classpath → JSON converter; H2 on classpath → in-memory DataSource). Your own beans override it |
| **Embedded server** | Tomcat inside the JAR; run with `java -jar` (no external Tomcat/WAR like the Servlets part) |
| **Opinionated defaults** | Port 8080, logging with Logback, sensible settings; change them in `application.properties` |
| **`spring-boot-starter-parent`** | Parent POM with managed dependency versions and plugin config |
| **Actuator** (optional starter) | Health checks, metrics: `/actuator/health` |
| **Devtools** (optional) | Auto-restart on code change |

| | Spring Framework | Spring Boot |
|---|---|---|
| What | The framework (IoC container + modules) | A tool **on top of** Spring that configures it |
| Setup | Manual (XML/Java config, server, versions) | Mostly automatic |
| Server | External (deploy WAR) | Embedded (run JAR) |
| Start an app | Create an `ApplicationContext` yourself | `SpringApplication.run(App.class, args)` |
| Replaces Spring? | — | No; it **uses** Spring. DI, beans, `@Autowired` are pure Spring Framework |

`@SpringBootApplication` = three annotations in one:

| Annotation | Does |
|---|---|
| `@SpringBootConfiguration` (a `@Configuration`) | This class can define `@Bean`s |
| `@EnableAutoConfiguration` | Turn on Boot's auto-configuration |
| `@ComponentScan` | Scan **this package and its sub-packages** for `@Component` classes |

That last point is why your classes must be in the main class's package (or below): a `@Component` in another package isn't found and you get "required a bean ... that could not be found".

---

## 8. Spring Initializr

**start.spring.io**: a web tool (and API) that generates a ready Spring Boot project. Also built into IntelliJ Ultimate (*New Project → Spring Boot*) and VS Code (Spring Initializr extension).

Options (current values read from the Initializr API):

| Option | Choices | Pick |
|---|---|---|
| Project | Gradle - Groovy (**default**), Gradle - Kotlin, **Maven** | Maven (lecturer) |
| Language | **Java**, Kotlin, Groovy | Java |
| Spring Boot | 4.2.1 (default), 4.1.x, 4.0.x, SNAPSHOTs | Latest non-SNAPSHOT |
| Group | `com.telusko` | reverse domain |
| Artifact / Name | `Part6-myApp` | project name |
| Package name | `com.telusko` | where the main class goes |
| Packaging | **Jar** (default), War | Jar |
| Java | 27, 25, 21, **17 (default)** | the JDK you have (25 here) |
| Dependencies | Spring Web, Lombok, Spring Data JPA, … | Part06/07 use **none** → `spring-boot-starter` only |

Then **Generate** (downloads a ZIP), unzip, open the folder in the IDE. Terminal commands for Linux/cmd/PowerShell were shown in [09_rest_api_web_services.md](09_rest_api_web_services.md) section 9.

Generated project:

```
Part6-myApp/
├── mvnw, mvnw.cmd, .mvn/          Maven wrapper (no Maven install needed)
├── pom.xml
└── src/
    ├── main/
    │   ├── java/com/telusko/Part6MyAppApplication.java     main class
    │   └── resources/application.properties                 spring.application.name=Part6-myApp
    └── test/java/com/telusko/Part6MyAppApplicationTests.java
```

`pom.xml` essentials (lecturer's Part06):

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
        <artifactId>spring-boot-starter</artifactId>        <!-- core + logging + auto-config, no web -->
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-test</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>
<build>
    <plugins>
        <plugin>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-maven-plugin</artifactId>   <!-- spring-boot:run, executable JAR -->
        </plugin>
    </plugins>
</build>
```

No versions on the starters: the parent manages them. `spring-boot-starter` (no web) means the app starts, runs `main` and exits. Part05 adds `spring-boot-starter-web`, so it keeps running as a web server.

---

## 9. First Spring Boot app (Part05)

```java
@SpringBootApplication
public class Part5DemoAppApplication {
    public static void main(String[] args) {
        SpringApplication.run(Part5DemoAppApplication.class, args);
    }
}

@RestController
public class Hello {
    @RequestMapping("/")
    public String greet() {
        return "Hello World, Welcome to Telusko";
    }
}
```

Run it and open `http://localhost:8080/` → `Hello World, Welcome to Telusko`. This is the same pattern tested in detail in the REST part ([09_rest_api_web_services.md](09_rest_api_web_services.md), the lecturer's `HomeController`).

---

## 10. Beans with Spring Boot: `@Component` and `getBean` (Part06)

```java
@Component                    // "Spring, create and manage an object of this class"
public class Dev {
    public void build() {
        System.out.println("working on Awesome Project");
    }
}

@SpringBootApplication
public class Part6MyAppApplication {
    public static void main(String[] args) {
        ApplicationContext context = SpringApplication.run(Part6MyAppApplication.class, args);
        Dev dev = context.getBean(Dev.class);     // ask the container, no "new"
        dev.build();
    }
}
```

Real output:

```
... Started Part6MyAppApplication in 0.799 seconds (process running for 6.09)
working on Awesome Project
```

- `SpringApplication.run` **returns the `ApplicationContext`** (the container).
- The `Dev` object was created at startup by Spring (component scan found `@Component`). `getBean` just hands it over.
- Bean name for `@Component` = class name with lowercase first letter: `dev`. Change with `@Component("myDev")`.
- Without `@Component`: `NoSuchBeanDefinitionException: No qualifying bean of type 'com.telusko.Dev' available`.

---

## 11. Autowiring with Spring Boot (Part07)

```java
@Component
public class Laptop implements Computer {
    public void compile() { System.out.println("Compiling with 404 bugs"); }
}

@Component
public class Desktop implements Computer {
    public void compile() { System.out.println("Compiling with 404 bugs but faster"); }
}

@Component
public class Dev {

    //field injection
    @Autowired
    @Qualifier("laptop")
    private Computer comp;

    //constructor injection
//    public Dev(Laptop laptop) {
//        this.laptop = laptop;
//    }

    //setter injection
//    @Autowired
//    public void setLaptop(Laptop laptop) {
//        this.laptop = laptop;
//    }

    public void build() {
        comp.compile();
        System.out.println("working on Awesome Project");
    }
}
```

**`@Autowired`** (`org.springframework.beans.factory.annotation`, Spring 2.5): "find a bean of this type and inject it". It works on fields, setters, constructors.

How Spring chooses the bean for `Computer comp`:

```
1. Find all beans whose type matches Computer        → laptop, desktop
2. Only one?                                          → use it
3. More than one:
     @Qualifier("name") on the injection point?       → use the bean with that name
     one bean marked @Primary?                        → use it
     a bean whose NAME equals the field/parameter name? → use it  (field "laptop" → bean "laptop")
     otherwise                                        → error: expected single matching bean but found 2
```

All variants were run:

| Variant | Real result |
|---|---|
| As committed: `@Qualifier("laptop")` | `Compiling with 404 bugs` / `working on Awesome Project` |
| No `@Qualifier` (field named `comp`) | **APPLICATION FAILED TO START** (below) |
| No `@Qualifier`, `@Primary` on `Desktop` | `Compiling with 404 bugs but faster` |
| `@Qualifier("laptop")` **and** `@Primary` on `Desktop` | `Compiling with 404 bugs`: **`@Qualifier` wins over `@Primary`** |
| `@Qualifier("lap")` (no such bean) | `required a bean of type 'com.telusko.Computer' that could not be found` |
| No `@Component` on either class | `required a bean of type 'com.telusko.Computer' that could not be found` |

The two-candidates failure (Spring Boot's failure analyzer prints a helpful report):

```
***************************
APPLICATION FAILED TO START
***************************

Description:

Field comp in com.telusko.Dev required a single bean, but 2 were found:
	- desktop: defined in file [...\Desktop.class]
	- laptop: defined in file [...\Laptop.class]

Action:

Consider marking one of the beans as @Primary, updating the consumer to accept multiple beans,
or using @Qualifier to identify the bean that should be consumed
```

"Accept multiple beans" means: `@Autowired List<Computer> computers;` or `Map<String, Computer>` gets **all** of them.

The three injection styles for the same `Dev`:

```java
// 1. Field injection (lecturer's choice in Part07)
@Autowired @Qualifier("laptop")
private Computer comp;

// 2. Setter injection
private Computer comp;
@Autowired
public void setComp(@Qualifier("laptop") Computer comp) { this.comp = comp; }

// 3. Constructor injection (recommended): no @Autowired needed with a single constructor (Spring 4.3+)
private final Computer comp;
public Dev(@Qualifier("laptop") Computer comp) { this.comp = comp; }
```

`@Autowired(required = false)` makes a dependency optional (stays `null` if there's no bean).

---

## 12. Spring without Boot (Part08)

To see what Boot hides, the lecturer builds a plain Maven project (quickstart archetype) with only Spring's IoC container:

```xml
<!-- https://mvnrepository.com/artifact/org.springframework/spring-context -->
<dependency>
    <groupId>org.springframework</groupId>
    <artifactId>spring-context</artifactId>
    <version>6.1.6</version>          <!-- current: 7.1.1 -->
</dependency>
```

`spring-context` pulls in `spring-core`, `spring-beans`, `spring-aop`, `spring-expression` and `spring-jcl` (logging).

```java
public class Dev {
    public void build() {
        System.out.println("working on Awesome Project");
    }
}

public class App {
    public static void main(String[] args) {
        ApplicationContext context = new ClassPathXmlApplicationContext("spring.xml");
        Dev obj = context.getBean(Dev.class);
        obj.build();
    }
}
```

`ClassPathXmlApplicationContext` (`org.springframework.context.support`) reads the bean definitions from `src/main/resources/spring.xml`.

**In the repo, Part08's `spring.xml` is an empty file (0 bytes).** Running it as committed:

```
Line 1 in XML document from class path resource [spring.xml] is invalid: Premature end of file.
```

With one bean in it (Part09 shows the file format):

```xml
<bean id="dev" class="com.telusko.Dev"/>
```

```
working on Awesome Project
```

> The lecturer's plain-Spring poms don't set a Java version. Maven 3.10 with JDK 25 then compiles for **Java 8** (`javap` showed class major version 52), which works for this code but blocks newer syntax (records, `var`, text blocks). Add `<maven.compiler.release>21</maven.compiler.release>` (or 25) to `<properties>`. The poms also still have `junit 3.8.1` from the old quickstart archetype (see the Maven part).

---

## 13. XML configuration: `<bean>` (Part09)

`src/main/resources/spring.xml`:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<beans xmlns="http://www.springframework.org/schema/beans"
       xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
       xsi:schemaLocation="
        http://www.springframework.org/schema/beans http://www.springframework.org/schema/beans/spring-beans.xsd">

    <bean id="dev" class="com.telusko.Dev">
    </bean>
    <bean id="dev1" class="com.telusko.Dev">
    </bean>
    <bean id="laptop" class="com.telusko.Laptop">
    </bean>
</beans>
```

- `<beans>`: the root; the `xmlns`/`schemaLocation` lines say which XML schema (`spring-beans.xsd`) the file follows. Copy them from the Spring docs; the IDE then autocompletes tags.
- `<bean id="dev" class="com.telusko.Dev">`: "create one object of this class, call it `dev`". `class` must be the **fully qualified** name. `name` is an alternative to `id` and allows aliases: `name="dev,developer"`.

The classes print from their constructors:

```java
public class Dev {
    public Dev() { System.out.println("Dev constructor"); }
    public void build() { System.out.println("working on Awesome Project"); }
}
public class Laptop {
    public Laptop() { System.out.println("Laptop constructor"); }
    public void compile() { System.out.println("Compiling"); }
}
```

The lecturer's `App` only creates the container (the `getBean` lines are commented out), and the output still shows **all three constructors**:

```
Dev constructor
Dev constructor
Laptop constructor
```

**Singleton beans are created when the container starts**, not when you ask for them. Two `<bean>`s of the same class = two objects.

Asking for beans (I added a `>> container ready` line after the context is created):

```java
Dev a = (Dev) context.getBean("dev");            // by id: returns Object, needs a cast
Dev b = context.getBean("dev", Dev.class);       // by id + type: no cast
Dev c = (Dev) context.getBean("dev1");
System.out.println("dev == dev ? " + (a == b) + ",  dev == dev1 ? " + (a == c));
```

```
Dev constructor
Dev constructor
Laptop constructor
>> container ready
dev == dev ? true,  dev == dev1 ? false
working on Awesome Project
```

Same id → same object (singleton); different bean definitions → different objects.

| Call | Real result with beans `dev` and `dev1` |
|---|---|
| `getBean(Dev.class)` | `No qualifying bean of type 'com.telusko.Dev' available: expected single matching bean but found 2: dev,dev1` |
| `getBean("developer")` | `No bean named 'developer' available` |

### Bean scope and lazy init in XML

```xml
<bean id="dev" class="com.telusko.Dev" scope="prototype"/>
<bean id="laptop" class="com.telusko.Laptop"/>
```
```java
Dev a = (Dev) context.getBean("dev");
Dev b = (Dev) context.getBean("dev");
System.out.println("same object? " + (a == b));
```
```
Laptop constructor
>> container ready
Dev constructor
Dev constructor
same object? false
```

A **prototype** bean isn't created at startup; **every `getBean` creates a new object**.

```xml
<bean id="dev" class="com.telusko.Dev" lazy-init="true"/>
```
```
Laptop constructor
>> container ready
Dev constructor          ← created only when first requested
```

`lazy-init` keeps it a singleton but delays creation until first use. (`<beans default-lazy-init="true">` makes all beans lazy.)

---

## 14. Setter and constructor injection in XML (Part10)

```java
public class Dev {
    private Laptop laptop;
    private int age;

    public Dev() { System.out.println("Dev constructor"); }
    public Dev(Laptop laptop) {
        this.laptop = laptop;
        System.out.println("Dev 1 constructor");
    }

    public int getAge() { return age; }
    public void setAge(int age) { this.age = age; }
    public Laptop getLaptop() { return laptop; }
    public void setLaptop(Laptop laptop) { this.laptop = laptop; }

    public void build() {
        System.out.println("working on Awesome Project");
        laptop.compile();
    }
}
```

### Constructor injection: `<constructor-arg>` (as committed)

```xml
<bean id="dev" class="com.telusko.Dev">
    <constructor-arg ref="lap1"/>
</bean>
<bean id="lap1" class="com.telusko.Laptop">
</bean>
```

```
Laptop constructor
Dev 1 constructor          ← the Dev(Laptop) constructor, after Laptop was created
working on Awesome Project
Compiling
```

Spring created `lap1` **first** (even though it's declared later), because `dev` needs it.

### Setter injection: `<property>`

```xml
<bean id="dev" class="com.telusko.Dev">
    <property name="laptop" ref="lap1"/>       <!-- calls setLaptop(lap1) -->
    <property name="age" value="12"/>          <!-- calls setAge(12), "12" converted to int -->
</bean>
<bean id="lap1" class="com.telusko.Laptop"/>
```

```
Dev constructor            ← no-arg constructor first...
Laptop constructor
>> container ready
age = 12                   ← ...then the setters
working on Awesome Project
Compiling
```

- `ref` = another bean (object); `value` = a simple value (String, numbers, boolean), converted to the property type.
- `name="laptop"` refers to the **setter** `setLaptop`, not the field.

| Mistake | Real result |
|---|---|
| `<property name="laptp" ...>` (typo) | `Invalid property 'laptp' of bean class [com.telusko.Dev]: Bean property 'laptp' is not writable or has an invalid setter method. Did you mean 'laptop'?` (at startup) |
| No `<property>`/`<constructor-arg>` for laptop | Starts fine; `build()` → `Cannot invoke "com.telusko.Laptop.compile()" because "this.laptop" is null` (**at runtime**) |

### More `<constructor-arg>` options (from the lecturer's commented lines)

```xml
<constructor-arg index="0" value="14"/>      <!-- for a Dev(int age) constructor, by position -->
<constructor-arg name="age" value="14"/>     <!-- by parameter name (needs -parameters, Spring Boot/IntelliJ add it) -->
<constructor-arg type="int" value="14"/>     <!-- by type -->
```

With several constructor arguments, `index`/`name`/`type` tell Spring which value goes where.

### Inner bean

```xml
<bean id="dev" class="com.telusko.Dev">
    <property name="laptop">
        <bean class="com.telusko.Laptop"/>     <!-- private to dev, no id needed -->
    </property>
</bean>
```

```
Dev constructor
Laptop constructor
>> container ready
age = 0
working on Awesome Project
Compiling
```

Other value types: `<null/>`, `<list>`, `<set>`, `<map>`, `<props>` for collections.

---

## 15. Autowiring in XML (Part11)

Instead of writing every `<property ref>`, let Spring find the dependency.

```java
public interface Computer { void compile(); }

public class Laptop implements Computer {
    public Laptop() { System.out.println("Laptop constructor"); }
    public void compile() { System.out.println("Compiling in Laptop"); }
}

public class Desktop implements Computer {
    public Desktop() { System.out.println("Desktop Constructor"); }
    public void compile() { System.out.println("Compiling in Desktop"); }
}

public class Dev {
    private Computer com;
    public Dev() { System.out.println("Dev constructor"); }
    public Dev(Computer comp) { this.com = comp; }
    public Computer getCom() { return com; }
    public void setCom(Computer com) { this.com = com; }
    public void build() {
        System.out.println("working on Awesome Project");
        com.compile();
    }
}
```

As committed:

```xml
<bean id="dev" class="com.telusko.Dev" autowire="byType">
<!--<property name="com" ref="com"/>-->
</bean>

<bean id="com" class="com.telusko.Laptop" primary="true">
</bean>

<bean id="com1" class="com.telusko.Desktop">
</bean>
```

```
Dev constructor
Laptop constructor
Desktop Constructor
working on Awesome Project
Compiling in Laptop
```

| `autowire=` | Spring injects through setters by… |
|---|---|
| `no` (default) | nothing; use `<property>`/`<constructor-arg>` |
| `byName` | bean whose **id equals the property name** (`setCom` → bean `com`) |
| `byType` | bean whose **type matches** the property type (`Computer`) |
| `constructor` | byType, through constructor parameters |

All variants run:

| Variant | Real result |
|---|---|
| `byType`, Laptop `primary="true"` (committed) | `Compiling in Laptop` |
| `byType`, **no** `primary` | `Unsatisfied dependency expressed through bean property 'com': No qualifying bean of type 'com.telusko.Computer' available: expected single matching bean but found 2: com,com1` |
| `byName`, bean `com` = Desktop, `com1` = Laptop | `Compiling in Desktop` (name `com` matched) |
| `byName` **plus** explicit `<property name="com" ref="com1"/>` | `Compiling in Laptop`: **explicit wiring beats autowiring** |
| `getBean(Computer.class)` with Laptop `primary="true"` | `Compiling in Laptop` (`primary` also decides `getBean` by type) |

Annotation equivalents: `primary="true"` ↔ `@Primary`, picking by name ↔ `@Qualifier`.

---

## 16. Java-based configuration: `@Configuration` and `@Bean`

The third way (after XML and `@Component`) is to write the configuration as Java code. Tested with Spring 7.1.1:

```java
@Configuration                       // this class replaces spring.xml
public class AppConfig {

    @Bean                            // bean name = method name: "laptop"
    public Laptop laptop() { return new Laptop(); }

    @Bean(name = {"desktop", "com2"})   // a name plus an alias
    @Scope("prototype")
    public Desktop desktop() { return new Desktop(); }

    @Bean
    public Dev dev(@Qualifier("desktop") Computer comp) {   // Spring passes the bean in
        return new Dev(comp);
    }
}
```

```java
var context = new AnnotationConfigApplicationContext(AppConfig.class);
System.out.println(">> container ready");
System.out.println(">> my beans: " + Arrays.stream(context.getBeanDefinitionNames())
        .filter(n -> !n.startsWith("org.springframework")).toList());
context.getBean(Dev.class).build();
System.out.println(">> desktop prototype: same? " + (context.getBean("desktop") == context.getBean("com2")));
System.out.println(">> laptop singleton: same? " + (context.getBean("laptop") == context.getBean(Laptop.class)));
context.close();
```

```
Laptop constructor
Desktop constructor
Dev constructor
>> container ready
>> my beans: [appConfig, laptop, desktop, dev]
working on Awesome Project
Compiling in Desktop
Desktop constructor
Desktop constructor
>> desktop prototype: same? false
>> laptop singleton: same? true
```

- A `@Bean` method's **return value** becomes the bean; you write the `new`, Spring calls the method and manages the result.
- Method **parameters** are injected (that's DI for `@Bean` methods). `@Qualifier` picks among several candidates.
- The prototype `Desktop` was still created at startup once, because the singleton `dev` needed one. Each later `getBean` made a new one.
- Aliases (`com2`) don't appear in `getBeanDefinitionNames()`.
- `@Configuration` itself is a bean (`appConfig`).
- `@Bean` is how you register objects of classes **you can't annotate** (library classes: `ObjectMapper`, `DataSource`, `RestClient`).

---

## 17. Annotation-based configuration: `@ComponentScan`, `@Component`, `@Value`

```java
@Configuration
@ComponentScan("com.telusko.ann")    // find @Component classes in this package
public class AppConfig { }

@Component
@Scope("prototype")
public class Laptop implements Computer { ... }

@Component("desk")                   // custom bean name
public class Desktop implements Computer { ... }

@Component
public class Dev {

    @Value("21")                    // inject a simple value
    private int age;

    @Autowired                      // two Computer beans: the FIELD NAME "laptop" picks the bean named laptop
    private Computer laptop;

    public Dev() { System.out.println("Dev constructor"); }

    public void build() {
        System.out.println("age " + age + ", working on Awesome Project");
        laptop.compile();
    }
}
```

```java
var context = new AnnotationConfigApplicationContext(AppConfig.class);
System.out.println(">> container ready");
context.getBean(Dev.class).build();
Dev byNew = new Dev();                         // made with new: not a Spring bean
System.out.println(">> object made with new, is it managed? " + (byNew == context.getBean(Dev.class)));
byNew.build();
```

```
Desktop constructor
Dev constructor
Laptop constructor
>> container ready
age 21, working on Awesome Project
Compiling in Laptop
Dev constructor
>> object made with new, is it managed? false
age 0, working on Awesome Project
>> Cannot invoke "com.telusko.ann.Computer.compile()" because "this.laptop" is null
```

- Two `Computer` beans (`laptop`, `desk`) and no `@Qualifier`/`@Primary`, yet it worked: the **field name `laptop`** matched the bean name (the last rule in section 11). Handy, but fragile: rename the field and it breaks. Prefer `@Qualifier`.
- **An object you create with `new` is not a Spring bean**: Spring never sees it, so `@Autowired` and `@Value` do nothing (`age 0`, `laptop` null). A very common beginner bug: always get beans from the container (or have them injected).

`@Value` can also read configuration: `@Value("${dev.age}")` reads `dev.age=21` from `application.properties` (Spring Boot) or a `@PropertySource` file, with a default `@Value("${dev.age:18}")`; and SpEL expressions `@Value("#{2 * 10}")`.

### Stereotype annotations

All of these are `@Component` (so they're found by component scanning). The different names document the **layer**, and some add behaviour:

| Annotation | Layer | Extra behaviour |
|---|---|---|
| `@Component` | general | — |
| `@Service` | business logic | none (just meaning) |
| `@Repository` | data access | Translates database exceptions into Spring's `DataAccessException` |
| `@Controller` | web (MVC) | Handles HTTP requests, returns views |
| `@RestController` | web (REST) | `@Controller` + `@ResponseBody` (REST part) |
| `@Configuration` | configuration | Holds `@Bean` methods |

Other useful annotations: `@Primary`, `@Qualifier`, `@Scope`, `@Lazy`, `@DependsOn("otherBean")`, `@Order`, `@Profile("dev")` (bean only active in a profile).

---

## 18. Bean scopes

| Scope | Objects per… | Created | Where |
|---|---|---|---|
| **`singleton`** (default) | **one per container** (per bean definition) | At startup (unless lazy) | everywhere |
| **`prototype`** | **new one per `getBean`/injection** | On request | everywhere |
| `request` | one per HTTP request | per request | web apps |
| `session` | one per HTTP session | per session | web apps |
| `application` | one per `ServletContext` | at startup | web apps |
| `websocket` | one per WebSocket session | | web apps |

- Spring's **singleton** is "one per container per bean definition", not the Gang-of-Four singleton pattern (private constructor, `getInstance()`). We had two `Dev` singletons (`dev`, `dev1`) in section 13.
- Singletons are shared by all threads, so don't keep per-request data in their fields (thread safety, see Core Java multithreading).
- A prototype injected into a singleton is created **once** (at the singleton's creation), not on every use. Use `ObjectProvider<T>` / `@Lookup` if you need a fresh one each time.

---

## 19. Bean lifecycle (the "object cycle" in Spring)

Order of events for one singleton bean, real output:

```java
@Component
public class Dev implements BeanNameAware, InitializingBean, DisposableBean {

    private Laptop laptop;

    public Dev() { System.out.println("1. Dev constructor (laptop = " + laptop + ")"); }

    @Autowired
    public void setLaptop(Laptop laptop) {
        this.laptop = laptop;
        System.out.println("3. setter injection: laptop set");
    }

    @Override public void setBeanName(String name) { System.out.println("4. BeanNameAware: my name is '" + name + "'"); }

    @PostConstruct
    public void init() { System.out.println("5. @PostConstruct: ready, dependencies available"); }

    @Override public void afterPropertiesSet() { System.out.println("6. InitializingBean.afterPropertiesSet"); }

    public void work() { System.out.println("7. in use"); }

    @PreDestroy
    public void cleanup() { System.out.println("8. @PreDestroy"); }

    @Override public void destroy() { System.out.println("9. DisposableBean.destroy"); }
}
```

```
1. Dev constructor (laptop = null)
2. Laptop constructor (dependency created first)
3. setter injection: laptop set
4. BeanNameAware: my name is 'dev'
5. @PostConstruct: ready, dependencies available
6. InitializingBean.afterPropertiesSet
>> container ready
7. in use
   Temp (prototype) @PostConstruct
>> closing container
8. @PreDestroy
9. DisposableBean.destroy
>> closed
```

```
 container starts
   └─► 1. instantiate (constructor)
       2. populate properties (dependency injection: setters/fields)
       3. Aware callbacks (BeanNameAware, ApplicationContextAware, ...)
       4. BeanPostProcessor "before init"   ← this is what calls @PostConstruct
       5. init: @PostConstruct → InitializingBean.afterPropertiesSet() → @Bean(initMethod=...) / XML init-method
       6. BeanPostProcessor "after init"    ← proxies (AOP, @Transactional) are created here
       7. ═══ bean in use ═══
 context.close() / app shutdown
       8. destroy: @PreDestroy → DisposableBean.destroy() → @Bean(destroyMethod=...) / XML destroy-method
```

- Inside the **constructor**, injected fields/setters are still `null` (`laptop = null` above). Put startup logic that needs dependencies in **`@PostConstruct`**.
- `@PostConstruct`/`@PreDestroy` are `jakarta.annotation` annotations. Plain Spring needs the `jakarta.annotation:jakarta.annotation-api` dependency (used here: 3.0.0); Spring Boot starters already include it.
- **Prototype beans get init callbacks but no destroy callbacks**: `Temp`'s `@PreDestroy` never printed. Spring doesn't track prototypes after handing them out.
- Destroy callbacks only run if the context is **closed**: `context.close()`, try-with-resources, or `registerShutdownHook()`. Spring Boot registers the shutdown hook for you.
- XML equivalent: `<bean id="dev" class="..." init-method="init" destroy-method="cleanup"/>`. Java config: `@Bean(initMethod = "init", destroyMethod = "cleanup")`.

---

## 20. Circular dependencies

```java
@Component
public class A { public A(B b) { } }

@Component
public class B { public B(A a) { } }
```

Real result (Spring 7.1.1):

```
UnsatisfiedDependencyException ... root cause: BeanCurrentlyInCreationException: Error creating bean with name 'a':
Requested bean is currently in creation: Is there an unresolvable circular reference or an asynchronous initialization dependency?
```

To build `A`, Spring needs a `B`; to build `B`, it needs an `A` that doesn't exist yet. With constructor injection this is impossible.

Fixes:
1. **Redesign** (best): usually a sign that one class does too much. Move the shared logic into a third bean both use.
2. Make one side `@Lazy` (`public A(@Lazy B b)`): Spring injects a proxy and resolves it later.
3. Setter/field injection on one side: plain Spring can resolve that with an early reference. **Spring Boot (2.6+) forbids circular references by default** anyway (`spring.main.allow-circular-references=false`), so don't count on it.

This is one more reason constructor injection is recommended: it shows such cycles immediately.

---

## 21. Three ways to configure Spring: comparison

| | XML (Part08–11) | Java config (`@Configuration` + `@Bean`) | Annotations (`@Component` + scan) |
|---|---|---|---|
| Where the wiring lives | `spring.xml` | Java class | On the classes themselves |
| Type-checked by compiler | ✘ (typos found at startup) | ✔ | ✔ |
| Works for library classes | ✔ | ✔ | ✘ (can't annotate code you don't own) |
| Verbosity | High | Medium | Low |
| Today | Legacy projects | Infrastructure beans (`DataSource`, `ObjectMapper`, security config) | Your own classes (controllers, services, repositories) |
| Container | `ClassPathXmlApplicationContext` | `AnnotationConfigApplicationContext` | `AnnotationConfigApplicationContext` / Spring Boot |

Spring Boot apps use **annotations + Java config**, with Boot's auto-configuration providing the rest. XML is still worth knowing to read older code, and it shows clearly what the annotations do.

| XML | Annotation / Java config |
|---|---|
| `<bean id="dev" class="com.telusko.Dev"/>` | `@Component` on `Dev`, or `@Bean Dev dev()` |
| `<property name="laptop" ref="lap1"/>` | `@Autowired` setter |
| `<constructor-arg ref="lap1"/>` | constructor parameter |
| `value="12"` | `@Value("12")` |
| `autowire="byType"` | `@Autowired` |
| `autowire="byName"` | `@Qualifier("name")` (or field-name match) |
| `primary="true"` | `@Primary` |
| `scope="prototype"` | `@Scope("prototype")` |
| `lazy-init="true"` | `@Lazy` |
| `init-method` / `destroy-method` | `@PostConstruct` / `@PreDestroy` |
| `<context:component-scan base-package="..."/>` | `@ComponentScan("...")` |

---

## 22. Running the projects

Spring Boot projects (Part05–07), from the project folder:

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

(Part06/07 have no web starter: they print their output and exit.)

Plain Spring projects (Part08–11 have no wrapper, so use installed Maven):

```bash
# Linux / macOS / Command Prompt
mvn compile exec:java -Dexec.mainClass=com.telusko.App
```
```powershell
# PowerShell: quote -D arguments
mvn compile exec:java "-Dexec.mainClass=com.telusko.App"
```

In the IDE: open the folder and click **Run** above `main` (that's what the lecturer does in IntelliJ).

---

## 23. Common errors

| Error | Cause | Fix |
|---|---|---|
| `No qualifying bean of type 'X' available` / `required a bean of type 'X' that could not be found` | No bean of that type: missing `@Component`, class outside the scanned package, missing `<bean>` | Add the annotation/bean; keep classes under the main class's package |
| `expected single matching bean but found 2: desktop,laptop` | Two beans fit an injection point or `getBean(Type)` | `@Qualifier`, `@Primary` / `primary="true"`, or inject `List<X>` |
| `No bean named 'developer' available` | Wrong bean id/name | Check the id (`@Component` default = class name with lowercase first letter) |
| `Premature end of file` in `spring.xml` | Empty/broken XML (Part08 as committed) | Add `<beans>` with at least one bean |
| `Bean property 'laptp' is not writable or has an invalid setter method` | `<property name>` doesn't match a setter | Fix the name (Spring even suggests it) |
| `NullPointerException ... "this.laptop" is null` | Dependency never injected, or the object was created with `new` | Wire it; get the object from the container |
| `BeanCurrentlyInCreationException` | Circular dependency | Redesign, `@Lazy` |
| `@PostConstruct` not called (plain Spring) | `jakarta.annotation-api` missing | Add the dependency |
| `@PreDestroy` not called | Context not closed, or bean is prototype | `context.close()` / shutdown hook; prototypes never get it |
| `package javax.annotation does not exist` | Old imports with Spring 6+/Boot 3+ | `jakarta.annotation.PostConstruct` |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Framework vs library | You call a library; a framework calls your code |
| Spring | Java framework with an IoC container at its core + modules (web, data, tx, security…) |
| Versions | Spring 6 ↔ Boot 3 (Java 17, `jakarta`); Spring 7 ↔ Boot 4 (current: 7.1.1 / 4.2.1) |
| IDEs | IntelliJ IDEA (lecturer; Spring tools in Ultimate), VS Code + Java & Spring Boot extension packs, Eclipse + Spring Tools |
| Plain object lifecycle | You `new` it; GC frees it whenever; no reliable destroy hook |
| Tight coupling | Class creates its own dependency (`new Laptop()` inside `Dev`) |
| IoC | Container, not your code, creates and wires objects ("don't call us, we'll call you") |
| DI | Dependencies are handed in: constructor (recommended), setter, field |
| Bean | Object created and managed by the Spring container |
| `ApplicationContext` | The container; eager singletons; `getBean(...)`; extends `BeanFactory` |
| `@Component` / stereotypes | Mark a class as a bean; `@Service`, `@Repository`, `@Controller`, `@RestController` |
| `@Autowired` | Inject by type; `@Qualifier` (wins) > `@Primary` > field/param name; else error |
| Spring Boot | Starters, auto-configuration, embedded server, defaults on top of Spring |
| `@SpringBootApplication` | `@SpringBootConfiguration` + `@EnableAutoConfiguration` + `@ComponentScan` (this package + sub-packages) |
| Spring Initializr | start.spring.io: pick Maven/Java/Boot version/JDK/dependencies → ZIP |
| Spring without Boot | `spring-context` + `ClassPathXmlApplicationContext("spring.xml")` |
| `<bean id class>` | Defines a bean; singletons created at container start |
| `<property>` | Setter injection; `ref` (bean) or `value` (simple) |
| `<constructor-arg>` | Constructor injection; `ref`, `value`, `index`, `name`, `type` |
| `autowire` | `byName` (id = property name), `byType`, `constructor`; explicit wiring wins |
| `primary="true"` / `@Primary` | Default choice among several beans of a type |
| `@Configuration` + `@Bean` | Java config; method's return value is the bean; parameters are injected |
| `@ComponentScan` | Find `@Component` classes in a package |
| `@Value` | Inject simple values / `${property}` / SpEL |
| Scopes | singleton (default, one per container), prototype (new each time), request, session, application |
| Lifecycle | constructor → DI → aware → `@PostConstruct` → `afterPropertiesSet` → use → `@PreDestroy` → `destroy` |
| Prototype lifecycle | Init callbacks yes, destroy callbacks no |
| `new` vs container | An object made with `new` isn't a bean: no injection |
| Circular dependency | Constructor cycle → `BeanCurrentlyInCreationException`; redesign or `@Lazy` |

---

## Check Yourself

1. What is the difference between a library and a framework? How does that relate to IoC?
<details><summary>Answer</summary>Your code calls a library; a framework calls your code (Tomcat calls `doGet`, JUnit calls `@Test` methods, Spring creates your objects). Handing control of object creation and flow to the framework is Inversion of Control.</details>

2. What problems come from `private Laptop laptop = new Laptop();` inside `Dev`?
<details><summary>Answer</summary>Tight coupling: switching to a Desktop means editing `Dev`; you can't pass in a fake for unit tests; every class builds its own copies; creation order and lifecycle must be managed by hand.</details>

3. Define IoC and DI and say how they're related.
<details><summary>Answer</summary>IoC: the principle that a container, not your code, controls object creation and wiring. DI: the technique of giving an object its dependencies from outside (constructor, setter, field). Spring implements IoC mainly through DI.</details>

4. Name the three kinds of dependency injection. Which is recommended, and why?
<details><summary>Answer</summary>Constructor, setter, field. Constructor injection: dependencies can be `final`, the object is never half-built, it's easy to test with `new Dev(fake)`, and circular dependencies show up immediately.</details>

5. What is a bean? Give three ways to define one.
<details><summary>Answer</summary>An object created and managed by the Spring container. `<bean id class>` in XML; a `@Bean` method in a `@Configuration` class; `@Component` (or `@Service`, `@Repository`, `@Controller`) on a class found by component scanning.</details>

6. `BeanFactory` vs `ApplicationContext`?
<details><summary>Answer</summary>`BeanFactory` is the basic container interface and creates beans lazily. `ApplicationContext` extends it, creates singletons eagerly at startup, and adds events, messages, resources, environment/profiles. You normally use `ApplicationContext`.</details>

7. Part09's `App` never calls `getBean`, yet "Dev constructor" prints twice and "Laptop constructor" once. Why?
<details><summary>Answer</summary>The XML defines three singleton beans (`dev`, `dev1`, `laptop`), and `ApplicationContext` creates all singletons when the container starts. Two definitions of `Dev` = two objects.</details>

8. With beans `dev` and `dev1` of class `Dev`, what do `getBean("dev") == getBean("dev")` and `getBean(Dev.class)` give?
<details><summary>Answer</summary>`true` (same singleton). `getBean(Dev.class)` throws `expected single matching bean but found 2: dev,dev1`.</details>

9. singleton vs prototype: when is each created and how many objects exist?
<details><summary>Answer</summary>Singleton: one object per bean definition, created at container startup (unless lazy). Prototype: a new object for every `getBean`/injection, created on request. In the test, two `getBean("dev")` on a prototype gave `same object? false`.</details>

10. What's the difference between `ref` and `value`, and between `<property>` and `<constructor-arg>`?
<details><summary>Answer</summary>`ref` points to another bean; `value` is a simple literal converted to the property's type. `<property>` uses the no-arg constructor and then the setter (setter injection); `<constructor-arg>` passes the dependency into a constructor (constructor injection).</details>

11. What happens with `<property name="laptp" ref="lap1"/>`, and what if you forget to inject `laptop` at all?
<details><summary>Answer</summary>The typo fails at startup: `Bean property 'laptp' is not writable or has an invalid setter method. Did you mean 'laptop'?`. A missing injection starts fine but fails at runtime with a `NullPointerException` when `laptop.compile()` runs.</details>

12. Explain `autowire="byName"` and `autowire="byType"`. What happened with byType, two `Computer` beans and no `primary`?
<details><summary>Answer</summary>byName injects the bean whose id equals the property name (`setCom` → `com`); byType injects the bean whose type matches. With two candidates and no primary: `expected single matching bean but found 2: com,com1`.</details>

13. `@Autowired private Computer comp;` with `@Component` Laptop and Desktop: what are three ways to fix the startup failure?
<details><summary>Answer</summary>`@Qualifier("laptop")` on the field; `@Primary` on one of the classes; or rename the field to match a bean name (`laptop`). (Or inject `List<Computer>` to get all.)</details>

14. Both `@Qualifier("laptop")` on the field and `@Primary` on `Desktop`: which is used?
<details><summary>Answer</summary>Laptop: `@Qualifier` at the injection point wins over `@Primary` (tested: "Compiling with 404 bugs").</details>

15. What does `@SpringBootApplication` contain, and why must your components be in the same package or below?
<details><summary>Answer</summary>`@SpringBootConfiguration`, `@EnableAutoConfiguration`, `@ComponentScan`. The component scan starts at the main class's package and goes into sub-packages only, so classes elsewhere aren't found.</details>

16. What does Spring Boot add on top of Spring Framework?
<details><summary>Answer</summary>Starters with matched versions, auto-configuration based on the classpath, an embedded server (run as a JAR), sensible defaults and `application.properties`, the Boot Maven plugin, Actuator/devtools. It uses Spring Framework underneath; DI/beans are still Spring.</details>

17. Why did Part08 fail as committed, and what would you add to its pom?
<details><summary>Answer</summary>Its `spring.xml` is empty → `Premature end of file`. Add at least one `<bean>`. In the pom, add `<maven.compiler.release>` (it compiled for Java 8 by default) and update the old JUnit 3.8.1.</details>

18. In the `@Configuration` example, how does `dev(@Qualifier("desktop") Computer comp)` get its argument, and why was "Desktop constructor" printed three times?
<details><summary>Answer</summary>Spring calls the `@Bean` method and injects its parameters like constructor arguments, using the qualifier to pick `desktop`. `desktop` is a prototype: one instance was created for `dev` at startup, then one for each of the two `getBean` calls.</details>

19. An object created with `new Dev()` has `age 0` and `laptop == null` although the class has `@Value("21")` and `@Autowired`. Why?
<details><summary>Answer</summary>Spring only processes objects it creates. `new` bypasses the container, so no injection happens. Get the bean from the context or have it injected.</details>

20. List the bean lifecycle steps in order, and say which ones a prototype bean misses.
<details><summary>Answer</summary>Constructor → dependency injection → Aware callbacks → `@PostConstruct` → `afterPropertiesSet` (→ custom init-method) → in use → on close: `@PreDestroy` → `destroy()` (→ custom destroy-method). Prototype beans get the init steps but no destroy callbacks.</details>

21. Why should startup logic that uses dependencies go into `@PostConstruct` instead of the constructor?
<details><summary>Answer</summary>With setter/field injection, dependencies are still `null` while the constructor runs (demo: `laptop = null`). They're set before `@PostConstruct` is called.</details>

22. What error do two beans that need each other in their constructors cause, and how do you fix it?
<details><summary>Answer</summary>`BeanCurrentlyInCreationException: Requested bean is currently in creation: Is there an unresolvable circular reference...`. Best fix: redesign (extract shared logic into a third bean); otherwise `@Lazy` on one constructor parameter. Spring Boot also forbids circular references by default.</details>

23. Map these XML settings to annotations: `primary="true"`, `scope="prototype"`, `lazy-init="true"`, `init-method`, `<property ref>`.
<details><summary>Answer</summary>`@Primary`, `@Scope("prototype")`, `@Lazy`, `@PostConstruct` (or `@Bean(initMethod=...)`), `@Autowired` on a setter (or constructor injection).</details>
