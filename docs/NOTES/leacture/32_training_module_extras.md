# Java Training Module: Extra Topics

- **What this file is:** the "JAVA TRAINING MODULE" sheet lists the topics a Java/Spring Boot trainee must know. Parts 1–31 already cover most of them (see the coverage map in [README.md](README.md)). This file covers the topics that were **missing or thin** in those parts:
  - Core Java: the full String method list, abstract class vs interface, `ArrayList` vs `LinkedList`, `Stack`/`Queue` method sets, thread life cycle and methods, `volatile`, deadlock, `ExecutorService`, garbage collection.
  - Spring Boot: how auto-configuration and starters work, MySQL/PostgreSQL/H2 configuration, entity mappings and DTO projections **inside one Spring Data JPA project**, validation extras, microservice communication clients, Actuator, Swagger/OpenAPI, Lombok, and testing with **Mockito, `@WebMvcTest`, `@DataJpaTest`, `@SpringBootTest`**.
- **Not in the video:** these sections are not tied to a timestamp. They build on the lecturer's style (the `Student`/`Alien`/`Product` examples, layered Spring Boot projects).
- **How these notes were made:** every program and project here was **run** on JDK 25.0.5.1 and Spring Boot 4.2.1 (December 2026). Outputs shown are real. Library versions used: springdoc-openapi 3.3.0, Lombok 1.18.48, H2 2.5.252, MySQL Connector/J 26.10.0 (not run, no MySQL installed).

---

## 1. Strings: the full method list

[01_core_java.md §38](01_core_java.md) explained what a String is, the constant pool and immutability, with six methods. Here is the list you use every day. Real output for `String t = "Navin Reddy";` and `String s = "  Navin Reddy  ";`:

| Method | Result | Since | Meaning |
|---|---|---|---|
| `s.length()` | `15` | 1.0 | Number of characters (spaces count) |
| `s.trim()` | `"Navin Reddy"` | 1.0 | Removes spaces (chars ≤ `' '`) at both ends |
| `s.strip()` | `"Navin Reddy"` | 11 | Like `trim()` but Unicode-aware (also removes other whitespace) |
| `"".isEmpty()` / `"   ".isBlank()` | `true` / `true` | 6 / 11 | Empty = length 0; blank = only whitespace |
| `t.charAt(6)` | `'R'` | 1.0 | Character at an index |
| `t.indexOf('e')` | `7` | 1.0 | First position, `-1` if absent |
| `t.lastIndexOf('d')` | `9` | 1.0 | Last position |
| `t.indexOf("xyz")` | `-1` | 1.0 | Not found |
| `t.contains("Red")` | `true` | 5 | Substring present? |
| `t.startsWith("Nav")` / `t.endsWith("dy")` | `true` / `true` | 1.0 | Prefix / suffix |
| `t.substring(6)` | `"Reddy"` | 1.0 | From index 6 to the end |
| `t.substring(0, 5)` | `"Navin"` | 1.0 | From 0 up to, **not including**, 5 |
| `t.toLowerCase()` / `toUpperCase()` | `"navin reddy"` | 1.0 | Case change |
| `t.replace('d', 'D')` | `"Navin ReDDy"` | 1.0 | Replaces **every** match (no regex) |
| `t.replaceAll("[aeiou]", "*")` | `"N*v*n R*ddy"` | 1.4 | Regex replace |
| `t.split(" ")` | `[Navin, Reddy]` | 1.4 | Regex split into `String[]` |
| `String.join("-", "a", "b", "c")` | `"a-b-c"` | 8 | Joins with a separator |
| `"java".equalsIgnoreCase("JAVA")` | `true` | 1.0 | Compare ignoring case |
| `"apple".compareTo("banana")` | `-1` | 1.0 | Negative / 0 / positive: dictionary order (used by sorting) |
| `"ab".repeat(3)` | `"ababab"` | 11 | Repeat |
| `String.valueOf(42)` | `"42"` | 1.0 | Any value → String |
| `"%s scored %d".formatted("Navin", 91)` | `"Navin scored 91"` | 15 | Same as `String.format(...)` |
| `"a\nb\n".lines().count()` | `2` | 11 | Stream of lines |
| `"hello".chars().filter(c -> c == 'l').count()` | `2` | 9 | `IntStream` of characters |
| `new StringBuilder(t).reverse()` | `"yddeR nivaN"` | 5 | String has no `reverse()`; use `StringBuilder` |
| `s.toCharArray()` | `char[]` | 1.0 | To an array |
| `s.intern()` | pooled copy | 1.0 | Returns the pool's instance |

`==` vs `equals()` (real output):

```java
String x = "Java", y = "Java", z = new String("Java");
x == y          // true : both literals point to the same pooled object
x == z          // false: new String makes a separate heap object
x.equals(z)     // true : same text
x == z.intern() // true : intern() returns the pooled object
```

**Every "change" method returns a new String.** `t.toUpperCase();` on its own line does nothing useful; write `t = t.toUpperCase();`. For many changes in a loop use `StringBuilder` ([01_core_java.md §39](01_core_java.md)).

> C++: `std::string` is mutable (`s[0] = 'n'` works). A Java `String` is like a `const std::string` that you share by reference.

Docs: [String (Java SE 25)](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/String.html).

---

## 2. Abstract class vs interface

[01_core_java.md §58 and §61](01_core_java.md) explained both. The interview question is "when do you use which?":

| | Abstract class | Interface |
|---|---|---|
| Keyword | `abstract class A` | `interface I` |
| A class can extend / implement | **one** | **many** |
| Constructors | Yes | No |
| Instance fields (state) | Yes, any | No: only `public static final` constants |
| Abstract methods | `abstract void m();` | every method without a body is `public abstract` |
| Methods with a body | Any | `default` (Java 8), `static` (Java 8), `private` (Java 9) |
| Access modifiers on members | Any | Methods are `public` (or `private` helpers) |
| `main` allowed | Yes | Yes (static) |
| Relationship | "is-a" with shared code and state | "can-do" capability, a contract |
| Example in the JDK | `AbstractList`, `HttpServlet` | `List`, `Comparable`, `Runnable` |

```java
interface Payable {                       // contract: anything that can be paid
    double amount();
    default String receipt() { return "Paid " + amount(); }   // Java 8 default method
}

abstract class Employee implements Payable {   // shared state + partial behaviour
    protected final String name;
    Employee(String name) { this.name = name; }
    abstract double monthlySalary();
    public double amount() { return monthlySalary(); }
}

class Developer extends Employee {
    Developer(String n) { super(n); }
    double monthlySalary() { return 90_000; }
}
```

**Rule of thumb:**
- Start with an **interface**. Spring injects by interface (`StudentRepo`, `PaymentService`), and a class can implement many.
- Add an **abstract class** when several implementations share fields and code; it can implement the interface (as above).
- Since Java 8 an interface can have `default` methods. The remaining differences are **state** (fields) and **constructors**, and the **single inheritance** of classes.

> C++ has no `interface` keyword: an interface is a class with only pure virtual functions (`virtual void m() = 0;`). Java's "one class, many interfaces" replaces C++ multiple inheritance and avoids the diamond problem for state.

---

## 3. `ArrayList` vs `LinkedList`, `Stack` and `Queue` method sets

### 3.1 `ArrayList` vs `LinkedList`

| | `ArrayList` | `LinkedList` |
|---|---|---|
| Inside | Resizable array (`Object[]`, grows by 1.5×) | Doubly linked nodes (`prev`, `item`, `next`) |
| `get(i)` / `set(i, x)` | **O(1)** | O(n): walks from the nearer end |
| `add(x)` at the end | O(1) amortized | O(1) |
| `add(0, x)` / `remove(0)` | O(n): shifts everything | **O(1)** |
| Insert/remove in the middle | O(n) shift | O(n) to find the spot, then O(1) to link |
| Memory per element | One reference | Node object: 3 references + object header |
| Implements | `List`, `RandomAccess` | `List`, **`Deque`** (also a queue/stack) |
| Cache friendliness | High (contiguous) | Low (nodes all over the heap) |
| Use | **Default choice** | Rarely; `ArrayDeque` is usually better for queues |

> C++: `ArrayList` ≈ `std::vector`, `LinkedList` ≈ `std::list`. Same trade-offs.

### 3.2 `Stack` (legacy) vs `ArrayDeque`

`java.util.Stack` (Java 1.0) extends `Vector`: every method is `synchronized` (slow) and it is also a `List`, so you can break the stack with `add(0, x)`. The Javadoc itself says: use `Deque`.

Real output after pushing 1, 2, 3:

```java
Deque<Integer> st = new ArrayDeque<>();  st.push(1); st.push(2); st.push(3);
System.out.println(st);        // [3, 2, 1]  top first
Stack<Integer> old = new Stack<>();      old.push(1); old.push(2); old.push(3);
System.out.println(old);       // [1, 2, 3]  printed as a Vector, top last
old.peek();                    // 3
old.search(1);                 // 3: 1-based distance from the top
```

| Stack operation | `Stack` | `Deque` (`ArrayDeque`) |
|---|---|---|
| Push | `push(x)` | `push(x)` = `addFirst(x)` |
| Pop | `pop()` (throws `EmptyStackException`) | `pop()` (throws `NoSuchElementException`) |
| Look at top | `peek()` (throws if empty) | `peek()` (returns `null` if empty) |
| Empty? | `empty()` / `isEmpty()` | `isEmpty()` |

### 3.3 `Queue` methods: throw vs return special value

| | Throws an exception | Returns `false`/`null` |
|---|---|---|
| Insert | `add(x)` | `offer(x)` |
| Remove head | `remove()` | `poll()` |
| Look at head | `element()` | `peek()` |

Use the right-hand column when "empty" or "full" is a normal case (bounded queues, polling loops).

| Implementation | Order | Notes |
|---|---|---|
| `ArrayDeque` | FIFO (or LIFO as stack) | Fastest general queue; no `null`s |
| `LinkedList` | FIFO | Allows `null`; more memory |
| `PriorityQueue` | Smallest first (or by a `Comparator`) | Binary heap; `poll()` O(log n) |
| `ArrayBlockingQueue`, `LinkedBlockingQueue` | FIFO, thread-safe | `put()` / `take()` wait; used by thread pools |

---

## 4. Multithreading in depth

[01_core_java.md §72–75](01_core_java.md) covered `Thread`, `Runnable`, priorities, `sleep()`, `join()`, race conditions and `synchronized`. This section adds the full life cycle, the method list, `volatile`, deadlock and the executor framework. All output below is real (`ThreadDemo.java`, JDK 25).

### 4.1 The six states (`Thread.State`)

```
                 start()
   NEW ───────────────────────► RUNNABLE ◄──────────────────────┐
                                 │   │  │                        │
       wants a lock held by      │   │  │ sleep(ms), wait(ms),   │
       another thread            │   │  │ join(ms)               │ time over / notify() /
                ▼                │   │  ▼                        │ lock free / interrupt()
             BLOCKED ────────────┘   │ TIMED_WAITING ────────────┤
                                     │                           │
                                     │ wait(), join()            │
                                     ▼                           │
                                  WAITING ───────────────────────┘
                                     
   run() finishes (or throws)  ──►  TERMINATED
```

Real output from code that forces each state:

```
1 NEW            // new Thread(...) not started
2 RUNNABLE       // just after start()
3 WAITING        // inside lock.wait()
4 TIMED_WAITING  // inside Thread.sleep(500)
5 BLOCKED        // waiting for synchronized(lock) that main holds
6 TERMINATED     // after join()
```

`RUNNABLE` covers both "running on a CPU" and "ready to run": Java does not separate them.

### 4.2 Thread methods

| Method | Static? | What it does |
|---|---|---|
| `start()` | | Creates the OS thread, which calls `run()`. Calling `start()` twice → `IllegalThreadStateException` |
| `run()` | | The task. Calling it directly runs it **on the current thread** |
| `Thread.sleep(ms)` | ✔ | Pause; **keeps** any locks held |
| `join()` / `join(ms)` | | Wait for that thread to end |
| `interrupt()` | | Asks the thread to stop: wakes it from `sleep`/`wait`/`join` with `InterruptedException` |
| `isInterrupted()` / `Thread.interrupted()` | / ✔ | Check the flag (the static one also clears it) |
| `setDaemon(true)` | | Background thread: the JVM exits without waiting for it. Set before `start()` |
| `setPriority(1..10)` | | A hint to the OS scheduler |
| `isAlive()` | | Started and not yet terminated |
| `getState()` | | One of the six states |
| `Thread.currentThread()` | ✔ | The running thread |
| `Thread.yield()` | ✔ | Hint: let other threads run |
| `wait()` / `notify()` / `notifyAll()` | (on `Object`) | Inside `synchronized`: release the lock and wait / wake one / wake all |

`start()` vs `run()` (real output):

```
run() on main        // r.run(): ordinary method call, no new thread
run() on Thread-3    // r.start(): a new thread runs it
```

`sleep()` vs `wait()`:

| | `sleep()` | `wait()` |
|---|---|---|
| Class | `Thread` (static) | `Object` |
| Needs `synchronized` | No | **Yes**, else `IllegalMonitorStateException` |
| Releases the lock | **No** | **Yes** |
| Wakes up | Time over or interrupt | `notify()`/`notifyAll()`, time over, interrupt |

### 4.3 Stopping a thread: `interrupt()`

`Thread.stop()` was deprecated in Java 1.2 and **since Java 20 it always throws `UnsupportedOperationException`**: it killed threads in the middle of updates. The correct way is cooperative:

```java
Thread worker = new Thread(() -> {
    while (!Thread.currentThread().isInterrupted()) {
        // do a piece of work
        try { Thread.sleep(1000); }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // restore the flag, then exit the loop
        }
    }
});
worker.start();
worker.interrupt();       // real run printed: "interrupted while sleeping"
```

Never swallow `InterruptedException` with an empty `catch`: the thread then can't be stopped.

### 4.4 `volatile`: visibility

Each CPU core may keep a variable in a register or cache. The JIT may also turn `while (flag)` into `if (flag) while (true)`. Then another thread's write is **never seen**. Real run:

```java
static boolean plainFlag = true;
static volatile boolean volatileFlag = true;
// loop threads: while (flag) i++;   main sets the flag to false after 100 ms
```

```
volatile loop stopped
plain-flag thread still alive after 1 s? true     // never stopped: had to be a daemon so the JVM could exit
```

`volatile` guarantees that every read sees the latest write (a "happens-before" edge). It does **not** make `count++` atomic, because `count++` is read, add, write: three steps.

### 4.5 Atomic classes vs `synchronized`

Four threads (from a pool) each doing 100,000 increments:

```
count++ = 286864, atomic = 400000 (expected 400000)
```

| Tool | Use for |
|---|---|
| `volatile` | A flag or a reference that one thread writes and others read |
| `AtomicInteger`, `AtomicLong`, `LongAdder` | Counters: lock-free `incrementAndGet()`, `compareAndSet()` |
| `synchronized` | Several fields that must change together |
| `ReentrantLock` | Like `synchronized` plus `tryLock(timeout)`, fairness, several conditions |
| `ConcurrentHashMap`, `CopyOnWriteArrayList` | Shared collections ([01 §76](01_core_java.md): `HashMap` is not thread-safe) |

### 4.6 Deadlock

Two threads, each holding one lock and waiting for the other's:

```java
Object A = new Object(), B = new Object();
Thread d1 = new Thread(() -> { synchronized (A) { sleep(100); synchronized (B) { } } }, "d1");
Thread d2 = new Thread(() -> { synchronized (B) { sleep(100); synchronized (A) { } } }, "d2");
```

Real output:

```
d1 BLOCKED, d2 BLOCKED
deadlocked threads found by JVM: 2      // ThreadMXBean.findDeadlockedThreads()
```

The four conditions (all needed): mutual exclusion, hold and wait, no preemption, **circular wait**.

How to avoid it:
- Always take locks in **the same order** (A then B everywhere). This breaks the circular wait.
- Use `tryLock(timeout)` and back off.
- Hold locks briefly; never call unknown code while holding one.

How to find it in production: `jstack <pid>` or `jcmd <pid> Thread.print` prints "Found one Java-level deadlock".

### 4.7 Executor framework (Java 5)

Creating a thread per task is expensive. A **thread pool** reuses a few threads:

```java
ExecutorService pool = Executors.newFixedThreadPool(4);

pool.submit(() -> System.out.println("Runnable: no result"));

Future<Integer> sum = pool.submit(() -> {          // Callable<Integer>: returns a value, may throw
    int s = 0;
    for (int i = 1; i <= 100; i++) s += i;
    return s;
});
System.out.println(sum.get());                       // 5050 (get() waits for the result)

pool.shutdown();                                     // no new tasks; finish queued ones
pool.awaitTermination(1, TimeUnit.SECONDS);          // true
```

| Factory | Pool |
|---|---|
| `newFixedThreadPool(n)` | n threads, unbounded queue |
| `newCachedThreadPool()` | Grows as needed, idle threads die after 60 s |
| `newSingleThreadExecutor()` | One thread: tasks run in order |
| `newScheduledThreadPool(n)` | `schedule(task, 5, SECONDS)`, `scheduleAtFixedRate(...)` |
| `newVirtualThreadPerTaskExecutor()` | **Java 21**: one cheap virtual thread per task |

| `Runnable` | `Callable<V>` |
|---|---|
| `void run()` | `V call() throws Exception` |
| No result, no checked exceptions | Returns a result through a `Future<V>` |

**Virtual threads** (Java 21, [JEP 444](https://openjdk.org/jeps/444)): real run of 10,000 tasks that each sleep 100 ms finished in well under a second:

```java
try (ExecutorService v = Executors.newVirtualThreadPerTaskExecutor()) {   // close() waits for all
    for (int i = 0; i < 10_000; i++) v.submit(() -> { Thread.sleep(100); return 0; });
}
```

Spring Boot 3.2+ uses them for request handling with `spring.threads.virtual.enabled=true`.

**`CompletableFuture`** (Java 8) chains async steps without blocking:

```java
String res = CompletableFuture.supplyAsync(() -> "data")
        .thenApply(String::toUpperCase)
        .thenCombine(CompletableFuture.supplyAsync(() -> 42), (s, n) -> s + "-" + n)
        .get();                       // "DATA-42"
```

Part 27 used it for Kafka send results ([27_spring_boot_kafka.md](27_spring_boot_kafka.md)).

---

## 5. Garbage collection

### 5.1 What it is

In C++ you call `delete` for every `new`; forgetting gives a leak, deleting twice crashes. In Java the **garbage collector (GC)** finds objects that no live code can reach and frees their memory automatically. [01 §33](01_core_java.md) showed where objects live (heap) and where references live (stack).

**Reachable** = there is a chain of references from a **GC root** to the object. GC roots are:
- local variables and parameters on the stacks of live threads;
- `static` fields of loaded classes;
- JNI references and objects used by the JVM itself.

Everything else is garbage, **even if objects point to each other** (Java does not use reference counting).

### 5.2 When does an object become eligible?

```java
Big a = new Big("a");
a = null;                          // 1. reference set to null

Big b = new Big("b");
b = new Big("c");                  // 2. reference re-pointed: object "b" is unreachable

make();                            // 3. static void make() { Big local = new Big("local"); }
                                   //    the local died when the method returned

Node n1 = new Node(), n2 = new Node();
n1.next = n2; n2.next = n1;
n1 = null; n2 = null;              // 4. "island of isolation": they point to each other, nothing points to them
```

Each `Big` holds 10 MB. Real GC log (`-Xlog:gc`) at the first `System.gc()`:

```
[0.010s][info][gc] Using G1
[0.546s][info][gc] GC(0) Pause Full (System.gc()) 92M->14M(50M) 8.274ms
```

92 MB → 14 MB: the four unreachable objects were freed; `c` (still referenced) stayed.

### 5.3 How it is achieved: generations and algorithms

Most objects die young (a request's DTOs, temporary strings). So the heap is split:

```
┌──────────────────── Heap ─────────────────────┐
│  Young generation             │ Old generation │
│  Eden │ Survivor S0 │ S1      │  (tenured)     │
└───────────────────────────────┴────────────────┘
Metaspace (class metadata, native memory, since Java 8; replaced PermGen)
```

1. New objects go into **Eden**.
2. When Eden is full, a **minor (young) GC** copies live objects to a survivor space. Dead ones cost nothing: the space is just reused.
3. Objects that survive several minor GCs are **promoted** to the old generation.
4. When the old generation fills up, a **major/full GC** runs: mark live objects, sweep dead ones, compact to remove gaps.

The basic steps: **mark** (walk from roots) → **sweep** (free unmarked) → **compact** (move live objects together).

| Collector | Flag | Since | Default? | Best for |
|---|---|---|---|---|
| Serial | `-XX:+UseSerialGC` | 1.0 | small machines (1 CPU / < 1792 MB) | tiny heaps, containers with 1 CPU |
| Parallel | `-XX:+UseParallelGC` | 1.4 | Java 5–8 | throughput (batch jobs) |
| **G1** | `-XX:+UseG1GC` | 7u4 | **Java 9+** | balanced; the default (checked: `UseG1GC = true {ergonomic}` on JDK 25) |
| ZGC | `-XX:+UseZGC` | 11 (production 15) | | very low pauses (< 1 ms), huge heaps; generational by default since Java 23 |
| Shenandoah | `-XX:+UseShenandoahGC` | 12 | | low pauses (in OpenJDK builds) |
| CMS | | 1.4 | | **removed in Java 14** |

"Stop-the-world" pause = all application threads stop while the GC works. G1, ZGC and Shenandoah do most of the work **concurrently** to keep pauses short.

### 5.4 `System.gc()`, `finalize()` and `Cleaner`

- `System.gc()` / `Runtime.getRuntime().gc()` only **request** a collection. The JVM may ignore it (`-XX:+DisableExplicitGC`). Don't call it in application code.
- `finalize()` was deprecated in Java 9 and is **deprecated for removal** since Java 18 ([JEP 421](https://openjdk.org/jeps/421)): it might never run, slows the GC and can resurrect objects.
- For resources (files, sockets, DB connections) use **try-with-resources** ([01 §71](01_core_java.md)). As a safety net for native memory, use `java.lang.ref.Cleaner` (Java 9). Real run:

```java
Cleaner cleaner = Cleaner.create();
Object res = new Object();
cleaner.register(res, () -> System.out.println("cleaner action ran"));
res = null;
System.gc();                       // printed: cleaner action ran
```

### 5.5 Reference types

| Type | Collected when | Use |
|---|---|---|
| Strong (`Big b = ...`) | Never while reachable | Normal code |
| `SoftReference` | Only when memory is low | Memory-sensitive caches |
| `WeakReference` | At the next GC | `WeakHashMap`, listeners |
| `PhantomReference` | After finalization; `get()` is always `null` | Cleanup tracking (what `Cleaner` uses) |

Real output:

```
before gc, weak.get() = weak
after  gc, weak.get() = null
```

### 5.6 Memory problems and tuning

- `OutOfMemoryError: Java heap space`: **live** objects don't fit. Real run with `-Xmx128m` keeping 10 MB objects in a list: `OutOfMemoryError after 10 x 10 MB: Java heap space`. GC can't free what is still referenced.
- **Memory leak in Java** = objects stay reachable by mistake: a `static List` that only grows, a cache without eviction, listeners never removed, `ThreadLocal`s in pooled threads.
- Useful flags:

| Flag | Meaning |
|---|---|
| `-Xms512m` / `-Xmx2g` | Initial / maximum heap |
| `-Xlog:gc` (Java 9+) | One line per GC (`-Xlog:gc*` for details) |
| `-XX:+HeapDumpOnOutOfMemoryError` | Write a `.hprof` file on OOM; open it in Eclipse MAT or VisualVM |
| `-XX:MaxRAMPercentage=75` | In containers: heap as a % of the container limit ([22_docker.md](22_docker.md)) |

- Tools: `jcmd <pid> GC.heap_info`, `jstat -gc <pid> 1000`, VisualVM, JDK Mission Control, and Actuator's `/actuator/metrics/jvm.memory.used` (§12).

---

## 6. Spring Boot auto-configuration and starters

[12_spring_framework.md §7](12_spring_framework.md) said "Boot configures things for you based on the classpath". This is **how**.

### 6.1 The chain

```
@SpringBootApplication
 ├── @SpringBootConfiguration     (= @Configuration)
 ├── @ComponentScan               (your package and sub-packages)
 └── @EnableAutoConfiguration
       └── loads every class listed in
           META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
           (in each spring-boot-*.jar; Boot 2.7+, replaced spring.factories)
             └── each is an @AutoConfiguration class full of @Conditional... @Bean methods
```

A simplified auto-configuration (real ones look like this):

```java
@AutoConfiguration
@ConditionalOnClass(DataSource.class)                 // only if JDBC is on the classpath
@EnableConfigurationProperties(DataSourceProperties.class)   // binds spring.datasource.*
public class DataSourceAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean                         // back off if YOU defined a DataSource
    DataSource dataSource(DataSourceProperties props) { ... HikariCP ... }
}
```

| Condition | Bean is created when |
|---|---|
| `@ConditionalOnClass(X.class)` | Class X is on the classpath (you added the starter) |
| `@ConditionalOnMissingClass` | Class is absent |
| `@ConditionalOnBean` / `@ConditionalOnMissingBean` | A bean of that type exists / doesn't |
| `@ConditionalOnProperty("spring.h2.console.enabled")` | A property has a value |
| `@ConditionalOnWebApplication` | It's a servlet/reactive web app |
| `@ConditionalOnResource` | A file exists |

That's why adding `spring-boot-starter-data-jpa` + `h2` "just works", and why **your own `@Bean` always wins**: the auto-configured one has `@ConditionalOnMissingBean`.

### 6.2 Seeing what was configured

- Start with `--debug` (or `debug=true` in `application.properties`): Boot prints the **Conditions Evaluation Report** with "Positive matches" and "Negative matches" and the reason for each.
- With Actuator, `GET /actuator/conditions` returns the same as JSON. In the demo project (§9) it listed `DataSourceAutoConfiguration`, `DataSourceAutoConfiguration.PooledDataSourceConfiguration` and others as matched.
- `GET /actuator/beans` lists every bean (the demo had `studentService`, the repositories, `dataSource`, …).

### 6.3 Turning one off

```java
@SpringBootApplication(exclude = DataSourceAutoConfiguration.class)
```

or `spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration` in properties. Use it when, for example, you have the JPA starter but no database yet. Note that Boot 4 moved many auto-configuration classes into new modules and packages: let the IDE import the class.

### 6.4 Starters

A **starter** is an empty jar whose `pom.xml` lists the right libraries with versions that work together. The versions come from `spring-boot-dependencies` (the BOM behind `spring-boot-starter-parent`, see [02_maven.md](02_maven.md)).

| Starter (Boot 4 name) | Brings |
|---|---|
| `spring-boot-starter-webmvc` (was `-web` in Boot 3; the old name still works) | Spring MVC, embedded Tomcat, Jackson |
| `spring-boot-starter-webflux` | Reactive web on Netty, `WebClient` |
| `spring-boot-starter-data-jpa` | Hibernate, Spring Data JPA, HikariCP |
| `spring-boot-starter-jdbc` | `JdbcTemplate`, HikariCP |
| `spring-boot-starter-validation` | Hibernate Validator |
| `spring-boot-starter-security` | Spring Security |
| `spring-boot-starter-actuator` | Health, metrics, info endpoints |
| `spring-boot-starter-data-mongodb` | MongoDB driver, Spring Data MongoDB |
| `spring-boot-starter-test` | JUnit 5, Mockito, AssertJ, Spring Test |
| `spring-boot-starter-webmvc-test`, `-data-jpa-test` (Boot 4) | Test slices for that module (§15) |

### 6.5 Running a Spring Boot app

| Way | Command |
|---|---|
| IDE | Run the class with `main` |
| Maven | `mvn spring-boot:run` (Windows: `mvnw.cmd spring-boot:run`) |
| Gradle | `gradle bootRun` |
| Jar | `mvn clean package` then `java -jar target/app-0.0.1-SNAPSHOT.jar` |
| Override a property | `java -jar app.jar --server.port=9090` or env var `SERVER_PORT=9090` |
| Choose a profile | `--spring.profiles.active=prod` |

`SpringApplication.run(...)` creates the `ApplicationContext`, runs auto-configuration, starts the embedded Tomcat and calls every `CommandLineRunner` bean.

### 6.6 `application.properties` vs `application.yml`, and profiles

```properties
# application.properties
server.port=8090
spring.datasource.url=jdbc:h2:mem:schooldb
```

```yaml
# application.yml (same thing; indentation matters)
server:
  port: 8090
spring:
  datasource:
    url: jdbc:h2:mem:schooldb
```

**Profiles:** `application-dev.properties` and `application-prod.properties` are loaded **on top of** `application.properties` when that profile is active. Beans can be limited with `@Profile("dev")` or `@Profile("!test")` (used in §9).

Property precedence (high → low, short list): command-line args → environment variables → `application-{profile}.properties` → `application.properties` → defaults in code.

Typed settings: bind a prefix to a record:

```java
@ConfigurationProperties(prefix = "school")
public record SchoolProps(String name, int maxStudents) { }
// + @ConfigurationPropertiesScan on the main class; then inject SchoolProps anywhere
```

---

## 7. Database configuration: H2, MySQL, PostgreSQL

Only the driver dependency and the `spring.datasource.*` lines change. The entities and repositories stay the same.

| | H2 (in memory) | MySQL | PostgreSQL |
|---|---|---|---|
| Dependency | `com.h2database:h2` (runtime) | `com.mysql:mysql-connector-j` (runtime) | `org.postgresql:postgresql` (runtime) |
| URL | `jdbc:h2:mem:schooldb` | `jdbc:mysql://localhost:3306/schooldb` | `jdbc:postgresql://localhost:5432/schooldb` |
| Default user | `sa`, empty password | `root` | `postgres` |
| Default port | (in process) | 3306 | 5432 |
| Auto-increment | identity | `AUTO_INCREMENT` | `generated ... as identity` / sequence |
| Use | Tests, demos | Common in Indian companies, AWS RDS | Used in parts 7–26 here |

```properties
# ---------- H2 ----------
spring.datasource.url=jdbc:h2:mem:schooldb
spring.datasource.username=sa
spring.datasource.password=
spring.h2.console.enabled=true            # http://localhost:8090/h2-console

# ---------- MySQL ----------
spring.datasource.url=jdbc:mysql://localhost:3306/schooldb?createDatabaseIfNotExist=true
spring.datasource.username=root
spring.datasource.password=${DB_PASSWORD}  # from an environment variable, never commit it

# ---------- PostgreSQL ----------
spring.datasource.url=jdbc:postgresql://localhost:5432/schooldb
spring.datasource.username=postgres
spring.datasource.password=${DB_PASSWORD}

# ---------- JPA (all) ----------
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.format_sql=true
spring.jpa.open-in-view=false
```

- The driver class and the Hibernate dialect are **detected from the URL**: `spring.datasource.driver-class-name` and `hibernate.dialect` are no longer needed (Hibernate 6 even warns that the dialect setting is deprecated).
- `?createDatabaseIfNotExist=true` is a MySQL driver option. PostgreSQL needs `CREATE DATABASE schooldb;` first.
- Setting the password from an environment variable:
  - Linux: `export DB_PASSWORD=...`
  - CMD: `set DB_PASSWORD=...`
  - PowerShell: `$env:DB_PASSWORD="..."`

`ddl-auto` values:

| Value | Does | Use |
|---|---|---|
| `none` | Nothing | Production (use Flyway/Liquibase migrations) |
| `validate` | Checks tables match entities; fails if not | Production safety check |
| `update` | Adds missing tables/columns, never drops | Development |
| `create` | Drops and creates at startup | Demos |
| `create-drop` | Like `create`, drops at shutdown | **Default for embedded DBs (H2)**, tests |

`spring.jpa.open-in-view=false`: Boot leaves it `true` by default and logs a warning. `true` keeps the DB session open while the JSON is written. That hides lazy-loading problems and holds connections longer. Turn it off and load what you need in the service (§9.6).

---

## 8. Project structure and layering

```
com.telusko.school
├── SchoolApplication.java          @SpringBootApplication (top package: scanning starts here)
├── entity/      Student, Department, Profile, Course     @Entity: database shape
├── dto/         StudentRequest, StudentResponse, ...     records: API shape
├── repo/        StudentRepo, ...                         interfaces extending JpaRepository
├── service/     StudentService, StudentNotFoundException business rules, @Transactional
├── web/         StudentController, ApiErrors             HTTP: URLs, status codes, validation
└── config/      DataLoader, CourseHealth                 beans, seed data, health checks
```

```
HTTP JSON ──► Controller ──► Service ──► Repository ──► Database
   ▲          (DTOs in/out)   (entities)   (entities)
   └────────── StudentResponse ◄── toDto(Student)
```

| Layer | Knows about | Must not |
|---|---|---|
| Controller | HTTP, DTOs, `@Valid` | Contain business rules or SQL |
| Service | Entities, repositories, transactions | Know about `HttpServletRequest` |
| Repository | Entities, queries | Call services |

**Why DTOs and not entities in the API?**
1. **Security:** the client can't set fields it shouldn't (`id`, `role`, `password`): "mass assignment".
2. **No infinite JSON:** `Student → Department → students → Student → …` recursion (§9.6).
3. **No lazy-loading errors** while Jackson writes the response.
4. **Stable API:** rename a column without breaking clients.
5. **Validation** belongs on the request DTO, not the entity.

Mapping by hand (`toDto` in §9.4) is clear for small projects. Libraries such as **MapStruct** generate mappers at compile time.

---

## 9. Entity mappings in a Spring Data JPA project (tested)

[10_orm.md](10_orm.md) and [11_hibernate.md §15](11_hibernate.md) explained the mappings with plain Hibernate. Here they are inside a **Spring Boot REST project** with DTOs, which the training module asks for. The project uses Boot 4.2.1, Java 25, H2 and Lombok.

### 9.1 The model

```
Profile 1───1 Student *───1 Department
                 *
                 │ student_course (join table)
                 *
               Course
```

| Relationship | Annotation on owning side | Foreign key lives in |
|---|---|---|
| Student 1–1 Profile | `@OneToOne @JoinColumn(name="profile_id")` | `student.profile_id` (unique) |
| Student *–1 Department | `@ManyToOne @JoinColumn(name="department_id")` | `student.department_id` |
| Department 1–* Student | `@OneToMany(mappedBy="department")` (inverse) | (same column) |
| Student *–* Course | `@ManyToMany @JoinTable(name="student_course")` | join table |
| Course *–* Student | `@ManyToMany(mappedBy="courses")` (inverse) | (same table) |

**Owning side** = the side with the foreign key / `@JoinColumn` / `@JoinTable`. Only changes on the owning side are saved. `mappedBy` marks the **inverse** side and names the owning field.

### 9.2 Entities

```java
@Entity
@Getter @Setter @NoArgsConstructor
public class Student {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    private int marks;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "profile_id")
    private Profile profile;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @ManyToMany
    @JoinTable(name = "student_course",
            joinColumns = @JoinColumn(name = "student_id"),
            inverseJoinColumns = @JoinColumn(name = "course_id"))
    private Set<Course> courses = new HashSet<>();

    public Student(String name, int marks) { this.name = name; this.marks = marks; }

    public void enroll(Course c) { courses.add(c); c.getStudents().add(this); }   // keep both sides in sync
}

@Entity @Getter @Setter @NoArgsConstructor @ToString(exclude = "students")
public class Department {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    private String name;
    @OneToMany(mappedBy = "department")
    private List<Student> students = new ArrayList<>();
    public Department(String name) { this.name = name; }
}

@Entity @Getter @Setter @NoArgsConstructor
public class Course {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    private String title;
    @ManyToMany(mappedBy = "courses")
    private Set<Student> students = new HashSet<>();
    public Course(String title) { this.title = title; }
}

@Entity @Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class Profile {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    private String email;
    private String phone;
}
```

The DDL Hibernate generated (real `show-sql` output):

```sql
create table course (id bigint generated by default as identity, title varchar(255), primary key (id))
create table department (id bigint generated by default as identity, name varchar(255), primary key (id))
create table profile (id bigint generated by default as identity, email varchar(255), phone varchar(255), primary key (id))
create table student (marks integer not null, department_id bigint, id bigint generated by default as identity,
                      profile_id bigint unique, name varchar(255) not null, primary key (id))
create table student_course (course_id bigint not null, student_id bigint not null, primary key (course_id, student_id))
alter table if exists student add constraint FK... foreign key (department_id) references department
alter table if exists student add constraint FK... foreign key (profile_id) references profile
alter table if exists student_course add constraint FK... foreign key (course_id) references course
alter table if exists student_course add constraint FK... foreign key (student_id) references student
```

`@OneToOne` produced `profile_id bigint unique`; `@ManyToMany` produced a join table with a composite primary key.

Choices worth knowing:

| Setting | Why |
|---|---|
| `Set` for `@ManyToMany` | A `List` makes Hibernate delete and re-insert all join rows on change; `Set` also blocks duplicate enrolment |
| `fetch = LAZY` on `@ManyToOne`/`@OneToOne` | Their default is `EAGER`; lazy avoids loading what you don't need |
| `cascade = ALL` on `profile` | Saving/deleting a student saves/deletes its profile (the profile belongs to it) |
| **No** cascade on `department`/`courses` | Deleting a student must not delete the department or the course |
| `orphanRemoval = true` | `student.setProfile(null)` deletes the old profile row |
| `@ToString(exclude = "students")` | Lombok's `toString()` would otherwise loop Department ↔ Student |
| No `@Data` on entities | `@Data`'s `equals/hashCode` on all fields breaks `Set`s and lazy proxies (§14) |

**Name clash found while testing:** the entity is called `Profile`, and Spring also has `@org.springframework.context.annotation.Profile`. Importing both with `.*` gave `reference to Profile is ambiguous`. Fix: write the full name `@org.springframework.context.annotation.Profile("!test")`, or rename the entity.

### 9.3 DTOs

```java
public record StudentRequest(
        @NotBlank(message = "name is required") @Size(max = 40) @NoDigits String name,
        @Min(0) @Max(100) int marks,
        @NotBlank @Email String email,
        @Pattern(regexp = "\\d{10}", message = "phone must be 10 digits") String phone,
        @NotNull Long departmentId,
        Set<Long> courseIds) { }

public record StudentResponse(Long id, String name, int marks, String email,
                              String department, List<String> courses) { }
```

The request takes **ids** for the department and courses. The response returns **names**. Neither exposes the entity.

### 9.4 Repository: derived, JPQL, native, projections, fetch join

```java
public interface StudentRepo extends JpaRepository<Student, Long> {

    // 1. derived query: Spring builds the JPQL from the method name
    List<Student> findByMarksGreaterThanOrderByMarksDesc(int marks);

    // 2. JPQL: entity and field names; s.department.name is an implicit join
    @Query("select s from Student s where s.department.name = :dept")
    List<Student> inDepartment(@Param("dept") String dept);

    // 3. native SQL: real table/column names, sent as is
    @Query(value = "select count(*) from student_course where course_id = :courseId", nativeQuery = true)
    long countEnrolled(@Param("courseId") Long courseId);

    // 4. interface projection: only name and marks are selected
    List<NameAndMarks> findByMarksLessThan(int marks);

    // 5. DTO (class-based) projection: JPQL constructor expression
    @Query("select new com.telusko.school.dto.StudentSummary(s.name, d.name) from Student s join s.department d")
    List<StudentSummary> summaries();

    // 6. fetch join: one query loads the student with its lazy associations
    @Query("select distinct s from Student s left join fetch s.department left join fetch s.profile left join fetch s.courses where s.id = :id")
    Optional<Student> findFull(@Param("id") Long id);

    @Query("select distinct s from Student s left join fetch s.department left join fetch s.profile left join fetch s.courses")
    List<Student> findAllFull();
}

public interface NameAndMarks { String getName(); int getMarks(); }        // interface projection
public record StudentSummary(String name, String department) { }            // DTO projection
```

**JPQL vs native SQL:**

| | JPQL (`@Query("...")`) | Native (`nativeQuery = true`) |
|---|---|---|
| Talks about | Entities and fields (`Student s`, `s.department.name`) | Tables and columns (`student_course`) |
| Portable across DBs | Yes: Hibernate translates | No: written for one DB |
| Checked at startup | Yes: a typo fails the app start | No: fails only when it runs |
| Joins | Follow associations (`join s.department d`, `join fetch`) | Write `JOIN ... ON` yourself |
| Can do | Everything common | DB-specific features: window functions, JSON operators, `LIMIT` hints, hints |
| Returns | Entities, DTOs (`select new`), scalars | Scalars, `Object[]`, interface projections, entities |
| Changes data | `@Modifying @Query("update ...")` + `@Transactional` | Same |

**Projections compared:**

| Kind | How | Pros / cons |
|---|---|---|
| Interface-based | Method returns `List<NameAndMarks>` (getters matching field names) | Shortest; Spring makes a proxy; works with derived queries |
| Class/record (DTO) | `select new pkg.Record(...)` in JPQL | Real objects, immutable, fully qualified class name needed |
| Dynamic | `<T> List<T> findByMarksLessThan(int m, Class<T> type)` | Caller picks the projection |
| Native + interface | `nativeQuery = true` + interface getters matching column **aliases** | For DB-specific SQL |

Real responses:

```
GET /api/students/summaries → [{"name":"Navin","department":"CSE"},{"name":"Kiran","department":"ECE"}]
GET /api/students/weak      → [{"marks":45,"name":"Kiran"}]
```

### 9.5 Service and controller

```java
@Service
@RequiredArgsConstructor                // Lombok: constructor for the final fields → constructor injection
@Slf4j                                  // Lombok: private static final Logger log
public class StudentService {
    private final StudentRepo studentRepo;
    private final DepartmentRepo departmentRepo;
    private final CourseRepo courseRepo;

    @Transactional(readOnly = true)
    public StudentResponse one(Long id) {
        return studentRepo.findFull(id).map(StudentService::toDto)
                .orElseThrow(() -> new StudentNotFoundException(id));
    }

    @Transactional
    public StudentResponse create(StudentRequest req) {
        Department dept = departmentRepo.findById(req.departmentId())
                .orElseThrow(() -> new IllegalArgumentException("No department " + req.departmentId()));
        Student s = new Student(req.name(), req.marks());
        s.setDepartment(dept);
        s.setProfile(new Profile(null, req.email(), req.phone()));     // saved by cascade
        Set<Long> ids = req.courseIds() == null ? Set.of() : req.courseIds();
        courseRepo.findAllById(ids).forEach(s::enroll);
        Student saved = studentRepo.save(s);
        log.info("Created student {} in {}", saved.getId(), dept.getName());
        return toDto(saved);
    }

    static StudentResponse toDto(Student s) {
        return new StudentResponse(s.getId(), s.getName(), s.getMarks(),
                s.getProfile() == null ? null : s.getProfile().getEmail(),
                s.getDepartment() == null ? null : s.getDepartment().getName(),
                s.getCourses().stream().map(Course::getTitle).sorted().toList());
    }
}

@RestController
@RequestMapping("/api/students")
@RequiredArgsConstructor
public class StudentController {
    private final StudentService service;

    @GetMapping("/{id}")
    public StudentResponse one(@PathVariable @Positive Long id) { return service.one(id); }

    @PostMapping
    public ResponseEntity<StudentResponse> create(@Valid @RequestBody StudentRequest req) {
        StudentResponse saved = service.create(req);
        return ResponseEntity.created(URI.create("/api/students/" + saved.id())).body(saved);
    }
    // GET all, DELETE, /summaries, /weak ...
}
```

Real calls (Linux/Git Bash; in CMD use `\"` inside `-d "..."`; in PowerShell use `curl.exe` and a here-string or `Invoke-RestMethod`):

```bash
curl http://localhost:8090/api/students
# [{"id":1,"name":"Navin","marks":91,"email":"navin@example.com","department":"CSE","courses":["Java","Spring"]},
#  {"id":2,"name":"Kiran","marks":45,"email":"kiran@example.com","department":"ECE","courses":["Java"]}]

curl -H "Content-Type: application/json" \
     -d '{"name":"Asha","marks":77,"email":"asha@example.com","phone":"9000000003","departmentId":1,"courseIds":[2]}' \
     http://localhost:8090/api/students
# 201 {"id":3,"name":"Asha","marks":77,"email":"asha@example.com","department":"CSE","courses":["Spring"]}

curl -X DELETE http://localhost:8090/api/students/2        # 204
```

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8090/api/students -ContentType "application/json" `
  -Body '{"name":"Asha","marks":77,"email":"asha@example.com","phone":"9000000003","departmentId":1,"courseIds":[2]}'
```

### 9.6 The three classic problems

**1. Infinite JSON recursion.** Returning the `Student` entity directly: Jackson writes `department`, then `department.students`, then each student's `department` again… → `StackOverflowError` / "Document nesting depth exceeds". Fixes, best first:
- return **DTOs** (done here);
- `@JsonIgnore` on the back reference;
- `@JsonManagedReference` (parent side) + `@JsonBackReference` (child side), used in [16_spring_boot_mvc_project.md](16_spring_boot_mvc_project.md).

**2. `LazyInitializationException`.** With `open-in-view=false`, touching `student.getDepartment().getName()` after the transaction ended fails: "could not initialize proxy - no Session". Fixes:
- map to DTOs **inside** the `@Transactional` service method;
- load what you need with `join fetch` (`findFull`) or `@EntityGraph(attributePaths = {"department", "courses"})`.

**3. N+1 queries.** `findAll()` = 1 query for N students, then accessing each student's lazy `department` = N more queries. Watch `show-sql`. Fixes:
- a `join fetch` query;
- `@EntityGraph`;
- `spring.jpa.properties.hibernate.default_batch_fetch_size=50` (loads proxies in batches with `IN (...)`).

Don't `join fetch` two **collections** (`List`s) in one query: Hibernate throws `MultipleBagFetchException`. One `Set` + to-one associations, as here, is fine.

---

## 10. Validation and error handling: the extra pieces

[09_rest_api_web_services.md §16–17](09_rest_api_web_services.md) covered the constraint list, `@Valid`, `@RestControllerAdvice` and `ProblemDetail`. The demo project uses the same `ApiErrors extends ResponseEntityExceptionHandler`. Real response for a bad body:

```bash
curl -H "Content-Type: application/json" -d '{"name":"","marks":150,"email":"nope","phone":"12","courseIds":[]}' http://localhost:8090/api/students
```

```json
{"detail":"Validation failed","status":400,"title":"Bad Request",
 "name":"name is required","marks":"must be less than or equal to 100","phone":"phone must be 10 digits",
 "departmentId":"must not be null","email":"must be a well-formed email address"}
```

Other real responses:
- `GET /api/students/99` → `404 {"detail":"Student 99 not found","status":404,"title":"Not Found"}`
- a missing department → `400 {"detail":"No department 9",...}` (from `@ExceptionHandler(IllegalArgumentException.class)`)

### 10.1 Validating `@PathVariable` and `@RequestParam` (and a trap)

Since **Spring 6.1** (Boot 3.2), constraints placed **directly on controller method parameters** are checked by built-in method validation:

```java
@GetMapping("/{id}")
public StudentResponse one(@PathVariable @Positive Long id) { ... }
```

`GET /api/students/0` → real result **`400 {"detail":"Validation failure","status":400,"title":"Bad Request"}`** (a `HandlerMethodValidationException`, handled by `ResponseEntityExceptionHandler`).

**Trap (tested):** many older tutorials add `@Validated` on the controller class. With it, the same request gave **500 Internal Server Error**. The class-level AOP validation ran first and threw `ConstraintViolationException`, which nothing handled. On Spring 6.1+:
- don't put `@Validated` on controllers;
- or, if you keep it, add `@ExceptionHandler(ConstraintViolationException.class)` returning 400.

`@Validated` is still the way to validate **service** method parameters and **validation groups**.

### 10.2 Nested objects

`@Valid` is not inherited by fields: for `record Order(@Valid @NotNull Address address, @Valid List<Item> items)` the `@Valid` on the field makes the validator check inside `Address` and each `Item`.

### 10.3 Custom constraint (tested)

```java
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = NoDigits.Validator.class)
public @interface NoDigits {
    String message() default "must not contain digits";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NoDigits, String> {
        @Override
        public boolean isValid(String value, ConstraintValidatorContext ctx) {
            return value == null || value.chars().noneMatch(Character::isDigit);   // leave null to @NotBlank
        }
    }
}
```

`POST` with `"name":"R2D2"` → real result `400 {..., "name":"must not contain digits"}`.

The three required members (`message`, `groups`, `payload`) are part of the [Jakarta Validation spec](https://jakarta.ee/specifications/bean-validation/). A validator should return `true` for `null` so that "required" stays a separate rule.

### 10.4 `@ControllerAdvice` vs `@RestControllerAdvice`

| | `@ControllerAdvice` | `@RestControllerAdvice` |
|---|---|---|
| Handler return value | View name (MVC pages), unless the method has `@ResponseBody` | Written as the response body (JSON) |
| Equals | `@Component` + advice | `@ControllerAdvice` + `@ResponseBody` |
| Use | JSP/Thymeleaf apps ([16](16_spring_boot_mvc_project.md)) | REST APIs |

Limit an advice to some controllers with `@RestControllerAdvice(basePackages = "com.telusko.school.web")`.

---

## 11. Microservice communication

### 11.1 Monolith vs microservices

| | Monolith | Microservices |
|---|---|---|
| Deploy | One jar/war | Many small services, each with its own DB |
| Scale | Whole app | Only the busy service |
| Tech | One stack | Each service can differ |
| Calls between modules | Method calls (fast, transactional) | **Network calls** (slow, can fail) |
| Data consistency | One DB transaction | Eventual consistency, sagas, events ([27 Kafka](27_spring_boot_kafka.md)) |
| Operations | Simple | Needs discovery, gateway, tracing, config ([26](26_microservices.md)) |
| Start with | **Small teams, new products** | Large teams, clear domains, independent scaling |

### 11.2 Ways one service calls another

Synchronous (HTTP), all tested against the demo app except `WebClient` and Feign (Feign was run in [26_microservices.md](26_microservices.md)):

```java
// 1. RestTemplate (Spring 3.0): template methods; maintenance mode, still common in old code
RestTemplate rt = new RestTemplate();
StudentResponse s = rt.getForObject("http://localhost:8090/api/students/{id}", StudentResponse.class, 1);

// 2. RestClient (Spring 6.1): fluent and blocking; the modern choice
RestClient rest = RestClient.create("http://localhost:8090");
List<StudentResponse> all = rest.get().uri("/api/students").retrieve()
        .body(new ParameterizedTypeReference<List<StudentResponse>>() {});
// 404 → throws HttpClientErrorException.NotFound (tested)

// 3. WebClient (Spring 5.0): non-blocking, returns Mono/Flux; needs spring-boot-starter-webflux
WebClient wc = WebClient.create("http://localhost:8090");
Mono<StudentResponse> m = wc.get().uri("/api/students/{id}", 1).retrieve().bodyToMono(StudentResponse.class);
StudentResponse blocking = m.block();          // only in non-reactive code

// 4. HTTP interface (Spring 6.0): declare an interface, Spring implements it (built-in "Feign")
@HttpExchange("/api/students")
interface StudentClient {
    @GetExchange("/{id}") StudentResponse one(@PathVariable Long id);
    @GetExchange List<StudentResponse> all();
}
StudentClient client = HttpServiceProxyFactory.builderFor(RestClientAdapter.create(rest)).build()
        .createClient(StudentClient.class);
client.one(2L).department();                   // "ECE" (tested)

// 5. OpenFeign (Spring Cloud): annotated interface + @EnableFeignClients, load-balanced via Eureka
@FeignClient("QUESTION-SERVICE")
interface QuizInterface {
    @GetMapping("question/generate")
    ResponseEntity<List<Integer>> getQuestionsForQuiz(@RequestParam String categoryName, @RequestParam Integer numQuestions);
}
```

| Client | Style | Blocking | Since | Use today |
|---|---|---|---|---|
| `RestTemplate` | Template methods | Yes | Spring 3.0 | Existing code only |
| `RestClient` | Fluent builder | Yes | Spring 6.1 | **New blocking code** |
| `WebClient` | Fluent, reactive | No (`Mono`/`Flux`) | Spring 5.0 | WebFlux apps, many parallel calls |
| HTTP interface (`@HttpExchange`) | Declarative interface | Either (adapter) | Spring 6.0 | Declarative clients without Spring Cloud |
| OpenFeign (`@FeignClient`) | Declarative interface | Yes | Spring Cloud | Spring Cloud projects with Eureka (part 26) |

Load balancing by service name: put `@LoadBalanced` on a `RestClient.Builder` (or `RestTemplate`/`WebClient.Builder`) bean. Then `http://QUESTION-SERVICE/...` is resolved through Eureka, as Feign does.

Asynchronous messaging (Kafka, RabbitMQ) decouples services in time: the caller does not wait and the receiver can be down. See [27_spring_boot_kafka.md](27_spring_boot_kafka.md).

| | Sync HTTP | Async messaging |
|---|---|---|
| Caller waits | Yes | No |
| Receiver must be up | Yes | No: messages wait in the broker |
| Good for | Queries needing an answer now | Events ("order placed"), long work, fan-out |

Always set **timeouts** on HTTP clients and use retries/circuit breakers (Resilience4j, [26_microservices.md §14](26_microservices.md)) so one slow service doesn't hang the caller.

---

## 12. Spring Boot Actuator (tested)

Actuator adds production endpoints: health, metrics, info, configuration.

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

By default only **`/actuator/health`** is exposed over HTTP (and `info` lost its default exposure in Boot 2.5). Expose more explicitly:

```properties
management.endpoints.web.exposure.include=health,info,metrics,beans,mappings,env,conditions,loggers
management.endpoint.health.show-details=always
management.info.env.enabled=true
info.app.name=School demo
info.app.version=1.0
```

Startup log: `Exposing 8 endpoints beneath base path '/actuator'`.

| Endpoint | Shows | Real result |
|---|---|---|
| `/actuator/health` | UP/DOWN with components | `{"components":{"courseHealth":{"details":{"courses":2},"status":"UP"},"db":{"details":{"database":"H2",...},"status":"UP"},"diskSpace":{...},"livenessState":...,"ping":...,"readinessState":...,"ssl":...},"groups":["liveness","readiness"],"status":"UP"}` |
| `/actuator/health/liveness` | Kubernetes liveness probe | `{"status":"UP"}` |
| `/actuator/info` | `info.*` properties, git/build info | `{"app":{"name":"School demo","version":"1.0"}}` |
| `/actuator/metrics` | Metric names | `application.ready.time`, `hikaricp.connections`, `jvm.memory.used`, `http.server.requests`, … |
| `/actuator/metrics/jvm.memory.used` | One metric | tags `area=heap/nonheap`, `id=G1 Eden Space, G1 Old Gen, Metaspace, ...` |
| `/actuator/metrics/http.server.requests?tag=uri:/api/students` | Requests to one URI | `COUNT 4.0`, `TOTAL_TIME 0.299`, `MAX 0.145`, status tags 200/201/400 |
| `/actuator/beans` | All beans | contains `studentService` |
| `/actuator/mappings` | All URL mappings | |
| `/actuator/env` | Properties and their sources (secrets masked) | |
| `/actuator/conditions` | Auto-configuration report (§6.2) | |
| `/actuator/loggers/{name}` | Read/change log levels at runtime | see below |
| `/actuator/shutdown` | Stops the app (POST) | disabled by default: real result **404** |
| `/actuator/prometheus` | Metrics for Prometheus | needs `micrometer-registry-prometheus` |

Change a log level without restarting (real):

```bash
curl -X POST -H "Content-Type: application/json" -d '{"configuredLevel":"DEBUG"}' http://localhost:8090/actuator/loggers/com.telusko.school
# 204
curl http://localhost:8090/actuator/loggers/com.telusko.school
# {"configuredLevel":"DEBUG","effectiveLevel":"DEBUG"}
```

**Custom health indicator** (the bean name minus `HealthIndicator`/the class name gives the component name `courseHealth`):

```java
import org.springframework.boot.health.contributor.Health;           // Boot 4 package
import org.springframework.boot.health.contributor.HealthIndicator;  // (Boot 3: org.springframework.boot.actuate.health)

@Component
public class CourseHealth implements HealthIndicator {
    private final CourseRepo repo;
    public CourseHealth(CourseRepo repo) { this.repo = repo; }

    @Override
    public Health health() {
        long n = repo.count();
        return n > 0 ? Health.up().withDetail("courses", n).build()
                     : Health.down().withDetail("reason", "no courses loaded").build();
    }
}
```

Any component `DOWN` → overall `DOWN` → HTTP **503**. The test in §15.4 checks exactly that.

**Security:** `env`, `beans`, `heapdump`, `loggers` reveal internals. In production:
- expose only `health,info,prometheus`;
- use `show-details=when-authorized`;
- protect `/actuator/**` with Spring Security ([17](17_spring_security.md)), or move it to another port with `management.server.port=9091`.

---

## 13. API documentation: Swagger / OpenAPI (tested)

[09 §24](09_rest_api_web_services.md) introduced OpenAPI. Setup with springdoc (no other config needed):

```xml
<dependency>
    <groupId>org.springdoc</groupId>
    <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
    <version>3.3.0</version>      <!-- springdoc 3.x = Boot 4; 2.x = Boot 3 -->
</dependency>
```

| URL | Real result |
|---|---|
| `http://localhost:8090/v3/api-docs` | `{"openapi":"3.1.0","info":{"title":"OpenAPI definition","version":"v0"},"servers":[{"url":"http://localhost:8090",...}],"paths":{"/api/students":{"get":{"tags":["student-controller"],"operationId":"all",...` |
| `http://localhost:8090/swagger-ui.html` | 200 → redirects to `/swagger-ui/index.html`: try every endpoint from the browser |

Describing the API:

```java
@Bean
OpenAPI schoolApi() {
    return new OpenAPI().info(new Info().title("School API").version("1.0").description("Students, departments, courses"));
}

@Tag(name = "Students")
@RestController
public class StudentController {
    @Operation(summary = "Get one student", description = "404 if the id does not exist")
    @ApiResponse(responseCode = "404", description = "Student not found")
    @GetMapping("/{id}") public StudentResponse one(@PathVariable Long id) { ... }
}
```

The validation annotations on the DTOs (`@NotBlank`, `@Size(max=40)`, `@Min/@Max`) appear in the generated schema as `required`, `maxLength`, `minimum`, `maximum`. Turn the UI off in production with `springdoc.swagger-ui.enabled=false` (and `springdoc.api-docs.enabled=false`).

---

## 14. Lombok in depth

Lombok generates code **at compile time** through an annotation processor: no runtime library. On JDK 23+ the processor must be listed explicitly; see [09 §25](09_rest_api_web_services.md) (`-Dlombok.version=1.18.48 -Dmaven.compiler.proc=full` or `annotationProcessorPaths` in the `pom.xml`, as in this project).

| Annotation | Generates |
|---|---|
| `@Getter` / `@Setter` | Getters/setters (on class or field) |
| `@ToString(exclude = "students")` | `toString()` |
| `@EqualsAndHashCode` | `equals()` and `hashCode()` |
| `@NoArgsConstructor` | No-arg constructor (JPA needs one) |
| `@AllArgsConstructor` | Constructor with all fields |
| `@RequiredArgsConstructor` | Constructor for `final` and `@NonNull` fields: **constructor injection** in services |
| `@Data` | `@Getter @Setter @ToString @EqualsAndHashCode @RequiredArgsConstructor` |
| `@Value` | Immutable class: all fields `private final`, getters, no setters (records do this natively, Java 16) |
| `@Builder` | `Student.builder().name("Navin").marks(91).build()` |
| `@Slf4j` | `private static final org.slf4j.Logger log = LoggerFactory.getLogger(X.class);` ([20_log4j.md](20_log4j.md)) |
| `@NonNull` | Null check that throws `NullPointerException` |
| `@SneakyThrows` | Throws checked exceptions without declaring them (avoid) |
| `@With` | `withMarks(95)` returns a copy with one field changed |

```java
@Builder
@Getter
public class Email {
    private final String to;
    @Builder.Default private final String subject = "(no subject)";
    private final String body;
}

Email e = Email.builder().to("a@x.com").body("Hi").build();   // subject = "(no subject)"
```

**Lombok and JPA entities:** don't use `@Data` on entities.
- Its `hashCode()` uses all fields. The `id` changes on save, so an entity "moves" inside a `HashSet`.
- Its `toString()`/`equals()` touch lazy collections, which triggers queries or `LazyInitializationException`.
- Bidirectional links make `toString()`/`hashCode()` recurse forever (`StackOverflowError`).

Use `@Getter @Setter @NoArgsConstructor` (as in §9.2). Write `equals/hashCode` on the id only if you need them.

**Records vs Lombok:** for DTOs, use Java **records** (§9.3). Use Lombok for entities (JPA needs a no-arg constructor and mutable fields) and for `@RequiredArgsConstructor` / `@Slf4j` / `@Builder`.

---

## 15. Testing: Mockito and Spring Boot test slices (tested)

[04_junit.md](04_junit.md) covered JUnit 5 itself. Real projects also need **fakes** for dependencies, and tests at different levels:

```
            ▲ slower, fewer
   @SpringBootTest        full app + DB (+ real port)
   @WebMvcTest / @DataJpaTest   one layer ("slice")
   Plain JUnit + Mockito  one class, no Spring
            ▼ faster, many
```

Real run of the demo project: **`Tests run: 15, Failures: 0, Errors: 0`**.

| Test class | Kind | Time |
|---|---|---|
| `StudentServiceTest` | Mockito unit | 0.18 s |
| `StudentControllerTest` | `@WebMvcTest` | 0.9 s |
| `StudentRepoTest` | `@DataJpaTest` | 0.8 s |
| `SchoolApplicationTests` | `@SpringBootTest` + MockMvc | 7 s (includes context start) |
| `ClientsTest` | `@SpringBootTest(RANDOM_PORT)` | 7.6 s |

Dependencies (Boot 4 splits test support per module):

```xml
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc-test</artifactId><scope>test</scope></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa-test</artifactId><scope>test</scope></dependency>
<!-- each brings spring-boot-starter-test: JUnit 5, Mockito, AssertJ, Hamcrest, JSONPath, Spring Test -->
```

### 15.1 Mockito basics

A **mock** is a fake object made from an interface or class. By default every method returns an "empty" value: `null`, `0`, `false`, an empty `Optional`/list. You **stub** what you need and **verify** what was called.

```java
@ExtendWith(MockitoExtension.class)        // JUnit 5 + Mockito, no Spring
class StudentServiceTest {

    @Mock StudentRepo studentRepo;
    @Mock DepartmentRepo departmentRepo;
    @Mock CourseRepo courseRepo;
    @InjectMocks StudentService service;   // real StudentService built with the mocks above
    @Captor ArgumentCaptor<Student> saved;

    @Test
    void createSavesStudentWithDepartmentAndProfile() {
        when(departmentRepo.findById(1L)).thenReturn(Optional.of(new Department("CSE")));   // stub
        when(courseRepo.findAllById(Set.of())).thenReturn(List.of());
        when(studentRepo.save(any(Student.class))).thenAnswer(inv -> {                     // dynamic answer
            Student s = inv.getArgument(0);
            s.setId(10L);
            return s;
        });

        StudentResponse r = service.create(new StudentRequest("Asha", 77, "a@x.com", "9000000003", 1L, null));

        assertThat(r.id()).isEqualTo(10L);
        assertThat(r.department()).isEqualTo("CSE");
        verify(studentRepo).save(saved.capture());                                          // called once
        assertThat(saved.getValue().getProfile().getEmail()).isEqualTo("a@x.com");
    }

    @Test
    void unknownDepartmentThrowsAndSavesNothing() {
        when(departmentRepo.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.create(new StudentRequest("X", 5, "x@x.com", null, 9L, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No department 9");
        verify(studentRepo, never()).save(any());
    }
}
```

| Mockito API | Meaning |
|---|---|
| `mock(X.class)` / `@Mock` | Create a mock |
| `@InjectMocks` | Create the class under test and inject the mocks (constructor first) |
| `when(m.call(args)).thenReturn(v)` | Stub a return value |
| `.thenThrow(new X())` | Stub an exception |
| `.thenAnswer(inv -> ...)` | Compute the return from the arguments |
| `doThrow(e).when(m).voidMethod()` | Stub a `void` method |
| `any()`, `eq(5)`, `anyLong()`, `argThat(x -> ...)` | Argument matchers (if one argument uses a matcher, all must) |
| `verify(m).call(args)` | Was called exactly once |
| `verify(m, times(2))`, `never()`, `atLeastOnce()` | Call counts |
| `verifyNoMoreInteractions(m)` | Nothing else was called |
| `ArgumentCaptor` / `@Captor` | Grab the argument that was passed, then assert on it |
| `spy(realObject)` / `@Spy` | Real object, some methods stubbed |

**Strict stubs:** `MockitoExtension` fails a test with `UnnecessaryStubbingException` if you stub something that is never used. That keeps tests honest.

**Mockito on JDK 21+:** the real run printed

```
Mockito is currently self-attaching to enable the inline-mock-maker. This will no longer work in future releases of the JDK.
WARNING: A Java agent has been loaded dynamically ...
```

The fix from the Mockito docs (tested: the warning disappeared) is to load Mockito as an agent in `pom.xml`:

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-dependency-plugin</artifactId>
    <executions><execution><goals><goal>properties</goal></goals></execution></executions>
</plugin>
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-surefire-plugin</artifactId>
    <configuration><argLine>-javaagent:${org.mockito:mockito-core:jar}</argLine></configuration>
</plugin>
```

### 15.2 `@WebMvcTest`: the web layer only

Starts only MVC beans: controllers, `@RestControllerAdvice`, Jackson, validation, filters. No services, no JPA, no real server. Dependencies of the controller are replaced with `@MockitoBean`.

```java
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;              // Boot 4 package
import org.springframework.test.context.bean.override.mockito.MockitoBean;          // Spring 6.2+

@WebMvcTest(StudentController.class)
class StudentControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean StudentService service;
    @MockitoBean StudentRepo repo;

    @Test
    void getOne() throws Exception {
        when(service.one(1L)).thenReturn(new StudentResponse(1L, "Navin", 91, "n@x.com", "CSE", List.of("Java")));
        mvc.perform(get("/api/students/1"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.name").value("Navin"))
           .andExpect(jsonPath("$.courses[0]").value("Java"));
    }

    @Test
    void missingStudentGives404ProblemDetail() throws Exception {
        when(service.one(99L)).thenThrow(new StudentNotFoundException(99L));
        mvc.perform(get("/api/students/99"))
           .andExpect(status().isNotFound())
           .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
           .andExpect(jsonPath("$.detail").value("Student 99 not found"));
    }

    @Test
    void invalidBodyGives400AndServiceIsNotCalled() throws Exception {
        mvc.perform(post("/api/students").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"","marks":150,"email":"nope"}"""))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.name").value("name is required"))
           .andExpect(jsonPath("$.marks").value("must be less than or equal to 100"));
        verify(service, never()).create(any());
    }
}
```

**`@MockBean` → `@MockitoBean`:**
- `@MockBean`/`@SpyBean` (Boot) were deprecated in **Boot 3.4** and removed in **Boot 4**.
- The replacements are `@MockitoBean`/`@MockitoSpyBean` from **Spring Framework 6.2**, package `org.springframework.test.context.bean.override.mockito`.

**Package moves in Boot 4** (real, from the jars):

| Annotation | Boot 3 package | Boot 4 package |
|---|---|---|
| `@WebMvcTest`, `@AutoConfigureMockMvc` | `org.springframework.boot.test.autoconfigure.web.servlet` | `org.springframework.boot.webmvc.test.autoconfigure` |
| `@DataJpaTest` | `org.springframework.boot.test.autoconfigure.orm.jpa` | `org.springframework.boot.data.jpa.test.autoconfigure` |
| `TestEntityManager` | same as `@DataJpaTest` | `org.springframework.boot.jpa.test.autoconfigure` |
| `@SpringBootTest`, `@LocalServerPort` | `org.springframework.boot.test.context` / `...test.web.server` | unchanged |

### 15.3 `@DataJpaTest`: the JPA layer only

Starts entities, repositories, an **embedded database** (H2 here) and `TestEntityManager`. Each test runs in a transaction that is **rolled back**, so tests don't affect each other.

```java
@DataJpaTest
class StudentRepoTest {
    @Autowired TestEntityManager em;
    @Autowired StudentRepo repo;
    Course java;

    @BeforeEach
    void data() {
        Department cse = em.persist(new Department("CSE"));
        java = em.persist(new Course("Java"));
        Student a = new Student("Navin", 91);
        a.setDepartment(cse);
        a.setProfile(new Profile(null, "n@x.com", "1"));
        a.enroll(java);
        Student b = new Student("Kiran", 45);
        b.setDepartment(cse);
        b.enroll(java);
        em.persist(a); em.persist(b);
        em.flush();
        em.clear();          // empty the persistence context so reads really go to the database
    }

    @Test
    void jpqlNativeAndProjections() {
        assertThat(repo.inDepartment("CSE")).hasSize(2);
        assertThat(repo.countEnrolled(java.getId())).isEqualTo(2);
        assertThat(repo.findByMarksLessThan(50)).singleElement()
                .satisfies(p -> assertThat(p.getName()).isEqualTo("Kiran"));
        assertThat(repo.summaries()).contains(new StudentSummary("Navin", "CSE"));
    }
}
```

Without `em.clear()`, the repository could return the objects already in memory and the test would not prove the query works. To test against the real database (PostgreSQL/MySQL), use Testcontainers with `@AutoConfigureTestDatabase(replace = NONE)`.

### 15.4 `@SpringBootTest`: the whole application

```java
@SpringBootTest                        // full context, mock servlet environment
@AutoConfigureMockMvc
@ActiveProfiles("test")                // DataLoader is @Profile("!test") → empty DB
class SchoolApplicationTests {
    @Autowired MockMvc mvc;

    @Test
    void contextLoadsAndListIsEmpty() throws Exception {
        mvc.perform(get("/api/students")).andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void healthIsDownWithoutCourses() throws Exception {
        mvc.perform(get("/actuator/health"))
           .andExpect(status().isServiceUnavailable())                                  // 503
           .andExpect(jsonPath("$.components.courseHealth.status").value("DOWN"));
    }
}
```

`@SpringBootTest(webEnvironment = RANDOM_PORT)` starts the **real** Tomcat on a free port (`@LocalServerPort int port`). `ClientsTest` used that to test `RestClient`, `RestTemplate` and the `@HttpExchange` client against the running app.

| Annotation | Loads | Database | Speed | Tests |
|---|---|---|---|---|
| none (+ `MockitoExtension`) | Nothing | Mocks | Fastest | Business logic |
| `@WebMvcTest` | MVC layer | Mocked (`@MockitoBean`) | Fast | URLs, JSON, status codes, validation, error handlers |
| `@DataJpaTest` | JPA layer | Embedded, rolled back | Fast | Queries, mappings |
| `@SpringBootTest` | Everything | Real config | Slow | Wiring, end-to-end flows |

Spring caches the context between test classes with the same configuration. Each different `@MockitoBean` set or profile creates a new context, which is slower.

Run the tests:

| Shell | Command |
|---|---|
| Linux / Git Bash | `./mvnw test` or `./mvnw test -Dtest=StudentServiceTest` |
| Command Prompt | `mvnw.cmd test -Dtest=StudentServiceTest` |
| PowerShell | `.\mvnw.cmd test "-Dtest=StudentServiceTest"` |

---

## Quick Revision

| Topic | Key point |
|---|---|
| String methods | Every "change" returns a new String; `strip/isBlank/repeat/lines` are Java 11 |
| `==` vs `equals` | Reference vs text; literals are pooled |
| Abstract class vs interface | Class: state + constructors, single inheritance. Interface: contract, many, `default` methods |
| `ArrayList` vs `LinkedList` | Array O(1) `get`; linked O(1) at ends; use `ArrayList` |
| `Stack` | Legacy, synchronized; use `ArrayDeque` |
| Queue methods | `add/remove/element` throw; `offer/poll/peek` return special values |
| Thread states | NEW, RUNNABLE, BLOCKED, WAITING, TIMED_WAITING, TERMINATED |
| `start()` vs `run()` | New thread vs plain call |
| `sleep` vs `wait` | `sleep` keeps the lock; `wait` releases it and needs `synchronized` |
| Stop a thread | `interrupt()` + check the flag; `stop()` throws since Java 20 |
| `volatile` | Visibility only, not atomicity (real: plain-flag loop never stopped) |
| Atomic | `AtomicInteger` 400000 vs `count++` 286864 |
| Deadlock | Circular wait; take locks in one order; `jstack` finds it |
| Executor | Thread pool; `Callable` returns `Future`; `shutdown()`; virtual threads Java 21 |
| GC | Frees unreachable objects; roots = stacks, statics; islands are collected |
| Generations | Eden → survivor → old; minor vs full GC |
| Collectors | G1 default since 9; ZGC low pause; CMS removed in 14 |
| `finalize()` | Deprecated for removal; use try-with-resources / `Cleaner` |
| Auto-configuration | `AutoConfiguration.imports` + `@ConditionalOn...`; your bean wins (`@ConditionalOnMissingBean`) |
| Conditions report | `--debug` or `/actuator/conditions` |
| Starters | Dependency bundles with matched versions; Boot 4: `-webmvc` |
| DB config | Change driver + `spring.datasource.*`; dialect auto-detected |
| `ddl-auto` | none / validate / update / create / create-drop (H2 default) |
| Layering | Controller (DTOs) → Service (`@Transactional`) → Repository (entities) |
| Owning side | Has the FK / `@JoinColumn`; `mappedBy` on the inverse |
| `@ManyToMany` | Use `Set`; join table with composite PK |
| JPQL vs native | Entities & portable & checked at start vs tables & DB-specific |
| Projections | Interface getters; `select new` record; dynamic `Class<T>` |
| JSON recursion | Return DTOs (or `@JsonIgnore` / managed-back reference) |
| N+1 | `join fetch`, `@EntityGraph`, batch size |
| Path-variable validation | Built-in since Spring 6.1; `@Validated` on controller → 500 trap |
| Custom constraint | Annotation + `ConstraintValidator`, `message/groups/payload` |
| Clients | `RestClient` (new, blocking), `WebClient` (reactive), `@HttpExchange` / Feign (declarative), `RestTemplate` (old) |
| Actuator | Only `health` exposed by default; `include=...`; custom `HealthIndicator`; secure it |
| Swagger | springdoc 3.x for Boot 4; `/v3/api-docs`, `/swagger-ui.html` |
| Lombok | `@RequiredArgsConstructor`, `@Slf4j`, `@Builder`; no `@Data` on entities |
| Mockito | `@Mock`, `@InjectMocks`, `when/thenReturn`, `verify`, `ArgumentCaptor` |
| Slices | `@WebMvcTest` + `@MockitoBean`; `@DataJpaTest` rolls back; `@SpringBootTest` full |
| Boot 4 tests | `@MockBean` removed → `@MockitoBean`; slice annotations moved packages |

---

## Check Yourself

1. What does `t.substring(0, 5)` return for `"Navin Reddy"`, and why does `t.toUpperCase();` alone not change `t`?
<details><summary>Answer</summary><code>"Navin"</code>: the end index is excluded. Strings are immutable; <code>toUpperCase()</code> returns a new String, which is lost unless you assign it (<code>t = t.toUpperCase();</code>).</details>

2. `String x = "Java"; String z = new String("Java");` What are `x == z`, `x.equals(z)` and `x == z.intern()`?
<details><summary>Answer</summary><code>false</code> (different objects), <code>true</code> (same text), <code>true</code> (<code>intern()</code> returns the pooled literal).</details>

3. Give three differences between an abstract class and an interface in Java 25.
<details><summary>Answer</summary>A class extends one abstract class but implements many interfaces; abstract classes can have instance fields and constructors, interfaces only constants; interface methods are public (except <code>private</code> helpers), abstract class members can have any access modifier.</details>

4. When is `LinkedList` faster than `ArrayList`, and why is `ArrayList` still the default?
<details><summary>Answer</summary>Adding/removing at the start (or via an iterator in the middle) is O(1) for <code>LinkedList</code> vs O(n) shifting for <code>ArrayList</code>. But <code>get(i)</code> is O(n) for the linked list, each node costs extra memory, and contiguous arrays are cache-friendly, so <code>ArrayList</code> wins in most real code. For queues use <code>ArrayDeque</code>.</details>

5. Why is `java.util.Stack` discouraged, and what replaces it?
<details><summary>Answer</summary>It extends <code>Vector</code>: every method is synchronized (slow) and it exposes <code>List</code> methods that break stack order. Use <code>Deque&lt;T&gt; s = new ArrayDeque&lt;&gt;()</code> with <code>push/pop/peek</code>.</details>

6. Name the six thread states and what puts a thread in BLOCKED vs WAITING.
<details><summary>Answer</summary>NEW, RUNNABLE, BLOCKED, WAITING, TIMED_WAITING, TERMINATED. BLOCKED: waiting to enter a <code>synchronized</code> block whose lock another thread holds. WAITING: called <code>wait()</code> or <code>join()</code> without a timeout.</details>

7. What happens if you call `run()` instead of `start()`?
<details><summary>Answer</summary>No new thread is created; <code>run()</code> executes on the calling thread like any method (real output: "run() on main").</details>

8. Why did the loop on the non-volatile flag never stop, and does `volatile` fix `count++`?
<details><summary>Answer</summary>Without <code>volatile</code> the JIT may hoist the read out of the loop or keep it in a register, so the write from main is never seen. <code>volatile</code> fixes visibility, not atomicity: <code>count++</code> is read-modify-write, so use <code>AtomicInteger</code> or <code>synchronized</code>.</details>

9. How do you stop a thread correctly?
<details><summary>Answer</summary>Call <code>interrupt()</code>; the thread checks <code>isInterrupted()</code> in its loop and catches <code>InterruptedException</code> from blocking calls (restoring the flag with <code>Thread.currentThread().interrupt()</code>) and exits. <code>Thread.stop()</code> throws <code>UnsupportedOperationException</code> since Java 20.</details>

10. What is a deadlock and the simplest way to prevent it?
<details><summary>Answer</summary>Two or more threads each hold a lock and wait for a lock another holds (circular wait), so none can continue. Always acquire locks in the same global order (or use <code>tryLock</code> with a timeout).</details>

11. `Runnable` vs `Callable`, and why use an `ExecutorService` instead of `new Thread()`?
<details><summary>Answer</summary><code>Callable&lt;V&gt;</code> returns a value and may throw checked exceptions; the result comes back through a <code>Future</code>. A pool reuses threads (creating one per task is costly), bounds concurrency and gives shutdown control.</details>

12. When does an object become eligible for garbage collection? Is an "island" of two objects that reference each other collected?
<details><summary>Answer</summary>When no chain of references from a GC root (thread stacks, static fields, JNI) reaches it: set to null, re-pointed, local out of scope. Yes, islands are collected, because Java uses reachability, not reference counting.</details>

13. Describe the young/old generation flow.
<details><summary>Answer</summary>New objects go to Eden; a minor GC copies survivors to a survivor space; objects surviving several minor GCs are promoted to the old generation; when old fills, a major/full GC marks, sweeps and compacts.</details>

14. Which GC is the default on JDK 25, and why shouldn't you rely on `finalize()` or `System.gc()`?
<details><summary>Answer</summary>G1. <code>System.gc()</code> is only a request that may be ignored; <code>finalize()</code> is deprecated for removal, may never run, and slows GC. Use try-with-resources, or <code>Cleaner</code> as a safety net.</details>

15. How does Spring Boot decide to create a `DataSource` bean, and why does your own `@Bean DataSource` win?
<details><summary>Answer</summary><code>@EnableAutoConfiguration</code> loads classes listed in <code>AutoConfiguration.imports</code>; <code>DataSourceAutoConfiguration</code> is <code>@ConditionalOnClass(DataSource.class)</code> and its bean method is <code>@ConditionalOnMissingBean</code>, so it backs off when you define one.</details>

16. How do you see which auto-configurations matched and why?
<details><summary>Answer</summary>Start with <code>--debug</code> / <code>debug=true</code> for the Conditions Evaluation Report, or call <code>/actuator/conditions</code>.</details>

17. What changes when moving from H2 to MySQL?
<details><summary>Answer</summary>The driver dependency (<code>com.mysql:mysql-connector-j</code>) and <code>spring.datasource.url/username/password</code> (password from an env var). The driver and dialect are auto-detected; entities and repositories don't change. Also choose <code>ddl-auto</code> (update in dev, validate/none + migrations in prod).</details>

18. In `Student @ManyToOne Department` / `Department @OneToMany(mappedBy="department")`, which is the owning side and where is the foreign key?
<details><summary>Answer</summary><code>Student</code> owns it; the FK column <code>department_id</code> is in the <code>student</code> table. <code>mappedBy</code> marks <code>Department.students</code> as the inverse side, which is not used to write the FK.</details>

19. Why use `Set` and not `List` for `@ManyToMany`, and why no `cascade` on it here?
<details><summary>Answer</summary>With a <code>List</code> (bag) Hibernate deletes and re-inserts all join rows on change, and duplicates are possible. Cascading REMOVE would delete the shared <code>Course</code> rows when one student is deleted.</details>

20. JPQL vs native query: give two differences.
<details><summary>Answer</summary>JPQL uses entity/field names, is portable and validated at startup; native uses table/column names, is DB-specific and only fails when executed, but allows DB-specific SQL features.</details>

21. Write a JPQL DTO projection that returns `StudentSummary(name, departmentName)`.
<details><summary>Answer</summary><code>@Query("select new com.telusko.school.dto.StudentSummary(s.name, d.name) from Student s join s.department d")</code> returning <code>List&lt;StudentSummary&gt;</code>. The fully qualified class name is required.</details>

22. Returning entities from a controller caused a `StackOverflowError`. Why, and what are the fixes?
<details><summary>Answer</summary>Bidirectional links make Jackson recurse Student → Department → students → Student… Return DTOs (best), or use <code>@JsonIgnore</code> on the back reference, or <code>@JsonManagedReference</code>/<code>@JsonBackReference</code>.</details>

23. What is the N+1 problem and two ways to fix it?
<details><summary>Answer</summary>One query loads N parents, then accessing a lazy association runs one query per parent. Fix with a <code>join fetch</code> query or <code>@EntityGraph</code>, or reduce it with <code>hibernate.default_batch_fetch_size</code>.</details>

24. `@PathVariable @Positive Long id` returned 500 in a test project. What was wrong?
<details><summary>Answer</summary>The controller had class-level <code>@Validated</code>, so AOP method validation threw <code>ConstraintViolationException</code>, which wasn't handled. Since Spring 6.1, remove <code>@Validated</code> from controllers: built-in validation throws <code>HandlerMethodValidationException</code>, handled as 400 by <code>ResponseEntityExceptionHandler</code>.</details>

25. Which three members must every custom constraint annotation have?
<details><summary>Answer</summary><code>String message()</code>, <code>Class&lt;?&gt;[] groups()</code>, <code>Class&lt;? extends Payload&gt;[] payload()</code>, plus <code>@Constraint(validatedBy = ...)</code> pointing at a <code>ConstraintValidator</code>.</details>

26. `RestTemplate`, `RestClient`, `WebClient`, `@HttpExchange`, Feign: which would you use for a new blocking Spring Boot 4 service, and which for a Spring Cloud app with Eureka?
<details><summary>Answer</summary><code>RestClient</code> (or an <code>@HttpExchange</code> interface backed by it) for new blocking code; Feign (or a <code>@LoadBalanced</code> <code>RestClient.Builder</code>) with Eureka service names. <code>WebClient</code> for reactive apps; <code>RestTemplate</code> only in existing code.</details>

27. Which Actuator endpoints are exposed over HTTP by default, and how do you add a custom health check?
<details><summary>Answer</summary>Only <code>health</code>. Expose others with <code>management.endpoints.web.exposure.include</code>. Implement <code>HealthIndicator</code> as a <code>@Component</code> and return <code>Health.up()/down().withDetail(...)</code>; any DOWN makes <code>/actuator/health</code> return 503.</details>

28. Why not put `@Data` on a JPA entity?
<details><summary>Answer</summary>Its <code>equals/hashCode</code> use all fields (the id changes on save, breaking <code>HashSet</code>s) and, with its <code>toString</code>, touch lazy and bidirectional associations, causing extra queries, <code>LazyInitializationException</code> or infinite recursion. Use <code>@Getter @Setter @NoArgsConstructor</code>.</details>

29. What do `@Mock`, `@InjectMocks` and `ArgumentCaptor` do?
<details><summary>Answer</summary><code>@Mock</code> creates a fake; <code>@InjectMocks</code> builds the real class under test with the mocks injected; <code>ArgumentCaptor</code> captures the argument passed to a mocked method so you can assert on it after <code>verify</code>.</details>

30. `@WebMvcTest` vs `@DataJpaTest` vs `@SpringBootTest`: what does each load?
<details><summary>Answer</summary><code>@WebMvcTest</code>: MVC layer only (controllers, advice, Jackson, validation); other beans via <code>@MockitoBean</code>. <code>@DataJpaTest</code>: entities, repositories, embedded DB, each test rolled back. <code>@SpringBootTest</code>: the whole application context (optionally a real server with <code>RANDOM_PORT</code>).</details>

31. What replaced `@MockBean` in Spring Boot 4?
<details><summary>Answer</summary><code>@MockitoBean</code> (and <code>@MockitoSpyBean</code>) from Spring Framework 6.2, package <code>org.springframework.test.context.bean.override.mockito</code>. <code>@MockBean</code> was deprecated in Boot 3.4 and removed in Boot 4.</details>
