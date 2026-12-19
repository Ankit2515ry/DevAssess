# JUnit

- **Video:** [starts at 16:13:17](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=58397s)
- **Reference:** [docs.junit.org](https://docs.junit.org/) (the video lists no source repo for JUnit)
- **Tested with:** JUnit 6.1.3, Maven 3.10.3 and JDK 25. The main examples were also run with JUnit 5.14.5, with the same results.

**JUnit 5 or 6?** The lecturer uses JUnit 5. JUnit 6 is the newer version and needs Java 17 or later. For everything in these notes, the code and the imports (`org.junit.jupiter.api`) are the same.

## 1. Testing and Unit Testing

**Testing** means checking that the software does what it should.

It is one step of the **SDLC** (Software Development Life Cycle):

```text
Requirements -> Design -> Develop -> Testing -> Deploy -> Maintain
                             |          |
                       unit testing   testing of the whole application
                       (developer)    (test engineer)
```

| | Testing | Unit testing |
|---|---|---|
| Who | Test engineer (QA) | Software developer |
| What | The whole application | One small part of the code |
| When | After developing | While developing |
| Speed | Slow | Milliseconds |
| Example | Log in, buy a product, check the bill | `divide(10, 2)` returns `5` |

A **unit** is the smallest part you can test alone. Usually it is one **method**, sometimes a class or a small group of classes.

### Why not test with main()?

```java
public static void main(String[] args) {
    System.out.println(new Calculator().divide(10, 2));   // 5, looks right?
}
```

- **You** must read the output and decide whether it is right.
- With 500 methods, nobody checks everything again after each change.

JUnit checks the result itself and tells you only what is wrong. If you change code later and break something, a test fails at once. This is called catching a **regression**.

**C++ comparison:** it is like running your solution against saved test cases with expected outputs, instead of checking by eye.

### Other levels

| Level | Checks |
|---|---|
| Unit test | One unit alone |
| Integration test | Several parts together, for example service and database |
| End-to-end test | The whole application, like a user |

## 2. What a Unit Testing Framework Does

From the lecturer's board:

| Step | In JUnit |
|---|---|
| 1. Prepare: set up the environment, write test methods | `@BeforeEach`, `@Test` |
| 2. Provide the testing input | Arguments of your method |
| 3. Run the test | IDE or `mvn test` |
| 4. Provide the expected output | First argument of `assertEquals` |
| 5. Perform the assertion: verify the result | `assertEquals(expected, actual)` |
| 6. Report the result: passed or failed | Green or red in the IDE, or the Maven output |

You write steps 1, 2, 4 and 5. JUnit does 3 and 6.

## 3. JUnit 5 Architecture

**JUnit 5 is not JUnit 4 + new features.** It was written again and split into parts:

```text
                     You (developer)
                  /        |         \
             Jupiter    Vintage    Extensions
                  \        |         /
                   v       v        v
   IDE, Maven --->      Platform
```

| Part | Work |
|---|---|
| **Platform** | Finds and starts tests. IDEs, Maven and Gradle talk to it |
| **Jupiter** | What you write new tests with: `@Test`, `assertEquals` and an engine to run them |
| **Vintage** | Runs **old** JUnit 3 and 4 tests on the new Platform |
| **Extensions** | Other tools that plug in, such as Spring and Mockito |

A **test engine** is the part that really runs the tests. Jupiter and Vintage each have one.

Because the Platform is separate, an IDE needs to support only the Platform, and it can then run any engine.

### JUnit 4 and JUnit 5

| | JUnit 4 | JUnit 5 and 6 |
|---|---|---|
| Structure | One JAR | Platform + Jupiter + Vintage |
| Minimum Java | 5 | 8 for JUnit 5, 17 for JUnit 6 |
| `@Test` import | `org.junit.Test` | `org.junit.jupiter.api.Test` |
| Test methods | Must be `public` | No need for `public` |
| Before and after each test | `@Before`, `@After` | `@BeforeEach`, `@AfterEach` |
| Before and after all tests | `@BeforeClass`, `@AfterClass` | `@BeforeAll`, `@AfterAll` |
| Skip a test | `@Ignore` | `@Disabled` |
| Expected exception | `@Test(expected = X.class)` | `assertThrows(X.class, () -> ...)` |
| Message in an assertion | **First** argument | **Last** argument |
| Lambdas | No | Yes |

## 4. Setting Up JUnit

### With Maven

Add this to `pom.xml`:

```xml
<properties>
  <maven.compiler.release>25</maven.compiler.release>
</properties>

<dependencies>
  <dependency>
    <groupId>org.junit.jupiter</groupId>
    <artifactId>junit-jupiter</artifactId>
    <version>6.1.3</version>
    <scope>test</scope>
  </dependency>
</dependencies>
```

`junit-jupiter` brings the API, parameterized tests and the engine. If you have Java 8 to 16, use `5.14.5`.

Spring Boot projects already have JUnit, through `spring-boot-starter-test` (or a similar test starter in Spring Boot 4).

### With Gradle

```groovy
dependencies {
    testImplementation 'org.junit.jupiter:junit-jupiter:6.1.3'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}

tasks.named('test') {
    useJUnitPlatform()
}
```

### In VS Code

1. Install the **Extension Pack for Java**. It contains **Test Runner for Java**.
2. Open the Maven project folder.
3. Open a test class and click the green triangle next to a test or the class.
4. The **Testing** view (flask icon) lists all tests.

To create a test class, right-click in your class → **Source Action...** → **Generate Tests...**.

### In Eclipse and IntelliJ

| IDE | Create | Run |
|---|---|---|
| Eclipse (the lecturer's) | Right-click class → New → JUnit Test Case | Run As → JUnit Test |
| IntelliJ | Right-click class → Generate → Test | Green triangle |

### In the terminal with Maven

| Command | What it runs |
|---|---|
| `mvn test` | All tests |
| `mvn test -Dtest=CalculatorTest` | One class |
| `mvn test -Dtest=CalculatorTest#divides` | One method |

In PowerShell, quote the last part: `mvn test "-Dtest=CalculatorTest#divides"`.

### In the terminal without Maven

Download `junit-platform-console-standalone-6.1.3.jar` from [Maven Central](https://central.sonatype.com/artifact/org.junit.platform/junit-platform-console-standalone) and call it `junit.jar`:

```bash
javac -d out -cp junit.jar Calculator.java CalculatorTest.java
java -jar junit.jar execute --class-path out --scan-class-path
```

## 5. Your First Test

`src/main/java/com/telusko/Calculator.java`:

```java
package com.telusko;

public class Calculator {
    public int divide(int a, int b) {
        return a / b;
    }
}
```

`src/test/java/com/telusko/CalculatorTest.java`:

```java
package com.telusko;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CalculatorTest {

    @Test
    void divides() {
        Calculator calculator = new Calculator();   // arrange

        int actual = calculator.divide(10, 2);      // act

        assertEquals(5, actual);                    // assert
    }
}
```

This order is called **AAA**: Arrange, Act, Assert.

- The test class is in the **same package** as the class, but under `src/test/java`. So it can also use its package-private methods.
- The class name should end in **`Test`**. Maven runs `*Test`, `Test*`, `*Tests` and `*TestCase`. A class named `Bad` was skipped without any warning.
- `import static` lets you write `assertEquals(...)` instead of `Assertions.assertEquals(...)`.

Result:

```text
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
```

If the expected value is `6`:

```text
org.opentest4j.AssertionFailedError: expected: <6> but was: <5>
```

| Word | Meaning |
|---|---|
| **Failure** | An assertion was wrong |
| **Error** | Something else went wrong, for example an unexpected exception |

## 6. @Test

`@Test` marks a method as a test.

- Import it from `org.junit.jupiter.api`. If your IDE offers `org.junit.Test`, that is JUnit 4.
- It tells the **test engine** which methods to run.
- The method can be `public`, `protected` or default (no modifier). Usually you write no modifier.

**Like `main()`?** `main` is where a program starts. Each `@Test` method is its own starting point, so you do not need a `main`. One class can have many tests.

### Rules

`Test.java` says in its Javadoc that the method must not be `private` or `static`, and must not return a value. If you break a rule, JUnit does **not** run the method:

```text
[WARNING] @Test method 'private void com.telusko.Bad.priv()' must not be private. It will not be executed.
[WARNING] @Test method 'static void com.telusko.Bad.st()' must not be static. It will not be executed.
[WARNING] @Test method 'int com.telusko.Bad.ret()' must not return a value. It will not be executed.
```

This is dangerous, because the build can still be green. Check the number after `Tests run`.

An **empty** `@Test` method passes, because nothing failed. A test without an assertion proves very little.

## 7. Assertions

An assertion compares what you expect with reality:

```text
expected == actual   ->  test passes
expected != actual   ->  test fails
```

Assertions are **static methods** of the class `org.junit.jupiter.api.Assertions`. (The board shortens the package and leaves out `.api`.)

**The expected value comes first:** `assertEquals(expected, actual)`. The other way round, the test still works, but the message is confusing.

| Method | Passes when |
|---|---|
| `assertEquals(exp, act)` | Values are equal. Objects are compared with `equals()` |
| `assertNotEquals(a, b)` | Values are different |
| `assertTrue(x)`, `assertFalse(x)` | The condition is true, false |
| `assertNull(x)`, `assertNotNull(x)` | The object is null, not null |
| `assertSame(a, b)` | Both are the **same object** (`==`) |
| `assertArrayEquals(exp, act)` | Arrays have the same content |
| `assertIterableEquals(exp, act)` | Two collections have the same elements in the same order |
| `assertInstanceOf(Type.class, x)` | The object has this type |
| `assertThrows(Type.class, code)` | The code throws this exception |
| `assertDoesNotThrow(code)` | The code throws nothing |
| `assertTimeout(time, code)` | The code is fast enough |
| `assertAll(code...)` | All the assertions inside pass |
| `fail(message)` | Never. It always fails |

`assertEquals` uses `equals()`, so your own class needs an `equals()` method, as in Core Java. Records already have one.

### double values

`0.1 + 0.2` is not exactly `0.3`. Give an allowed difference, called **delta**:

```java
assertEquals(0.3, 0.1 + 0.2, 0.0001);
```

You know this from competitive programming as comparing with an epsilon.

## 8. assertArrayEquals()

It checks three things:

1. Both arrays have the same **number** of elements.
2. The **elements** are equal.
3. The **order** is the same.

```java
@Test
void sortsNumbers() {
    int[] actual = {3, 1, 2};
    Arrays.sort(actual);
    assertArrayEquals(new int[]{1, 2, 3}, actual);
}
```

| Mistake | Message |
|---|---|
| Wrong length | `array lengths differ, expected: <3> but was: <2>` |
| Wrong order | `array contents differ at index [1], expected: <2> but was: <3>` |

**Do not use `assertEquals` for arrays.** It fails even when the content is the same, because arrays do not override `equals()`, so two different arrays are never equal.

## 9. Messages and Lazy Evaluation

The last argument can be a message, shown only when the test fails:

```java
assertEquals(6, 5, "10 / 2 should be 6");
```

```text
10 / 2 should be 6 ==> expected: <6> but was: <5>
```

Building a message can cost time. `"Result for " + hugeObject` is built **every** time, also when the test passes. With a lambda, it is built **only when the test fails**. This is **lazy evaluation**:

```java
assertEquals(5, actual, () -> "Result for " + hugeObject);
```

### From interface to lambda

The parameter is a `Supplier<String>` from Java 8. Its one abstract method is `T get()`.

```java
// 1. Normal class
class MessageSupplier implements Supplier<String> {
    public String get() {
        return "10 / 2 should be 5";
    }
}
assertEquals(5, actual, new MessageSupplier());

// 2. Anonymous class
assertEquals(5, actual, new Supplier<String>() {
    @Override
    public String get() {
        return "10 / 2 should be 5";
    }
});

// 3. Lambda
assertEquals(5, actual, () -> "10 / 2 should be 5");
```

JUnit calls `get()` only if the assertion fails. With a lambda that printed a line, a passing test printed nothing.

## 10. fail()

`fail()` makes a test fail directly:

```java
@Test
void discount() {
    fail("Not written yet");
}
```

Use it as a reminder for a test you have not written, or for a line the program should never reach.

## 11. assertThrows()

Sometimes an exception is the **correct** result:

```java
@Test
void divideByZero() {
    assertThrows(ArithmeticException.class, () -> calculator.divide(10, 0));
}
```

It also returns the exception, so you can check the message:

```java
ArithmeticException e =
        assertThrows(ArithmeticException.class, () -> calculator.divide(10, 0));
assertEquals("/ by zero", e.getMessage());
```

### Why a lambda is needed

Without it, `calculator.divide(10, 0)` would run **before** `assertThrows` starts, and its exception would end the test. The lambda hands over the code **without running it**. JUnit runs it inside its own `try`/`catch`.

The parameter is JUnit's interface `Executable`:

```java
@FunctionalInterface
public interface Executable {
    void execute() throws Throwable;
}
```

```java
// 1. Anonymous class
assertThrows(ArithmeticException.class, new Executable() {
    @Override
    public void execute() {
        calculator.divide(10, 0);
    }
});

// 2. Lambda
assertThrows(ArithmeticException.class, () -> calculator.divide(10, 0));
```

It looks like `Runnable`, but `execute()` may also throw checked exceptions.

| Case | Result |
|---|---|
| The exact exception is thrown | Pass |
| A **subclass** is thrown | Pass. `RuntimeException.class` accepts `ArithmeticException` |
| Another exception is thrown | `Unexpected exception type thrown` |
| Nothing is thrown | `Expected java.lang.ArithmeticException to be thrown, but nothing was thrown.` |

`assertThrowsExactly` does not accept subclasses.

## 12. assertTimeout()

It fails if the code is too slow:

```java
@Test
void isFast() {
    assertTimeout(Duration.ofMillis(50), () -> sorter.sort(numbers));
}
```

`Duration` is from `java.time`.

| | `assertTimeout` | `assertTimeoutPreemptively` |
|---|---|---|
| When the time is over | Waits until the code ends, then fails | **Stops** the code and fails at once |
| Message | `execution exceeded timeout of 50 ms by 250 ms` | `execution timed out after 50 ms` |
| Thread | Same thread | Another thread |

With code that slept 300 ms, the first took about 300 ms and the second about 60 ms.

For a possible endless loop, the second one is needed. Be careful with it in Spring tests that use transactions, because the code runs in another thread. `@Timeout(2)` above a test is a short way to set a limit in seconds.

These limits find very slow code. They are not exact speed measurements, because computers have different speeds.

## 13. Lifecycle Methods

Many tests need the same preparation. Lifecycle methods avoid repeating it.

| Annotation | Runs | Typical use | Must be static? |
|---|---|---|---|
| `@BeforeAll` | Once, before all tests | Open a database connection | Yes |
| `@BeforeEach` | Before **every** test | Create a new object | No |
| `@AfterEach` | After **every** test | Clean up test data | No |
| `@AfterAll` | Once, after all tests | Close the connection | Yes |

```java
class LifecycleTest {

    LifecycleTest() {
        System.out.println("Test obj is created before test method");
    }

    @BeforeAll
    static void beforeAll() { System.out.println("Before all test"); }

    @BeforeEach
    void beforeEach() { System.out.println("Before test"); }

    @Test
    void one() { System.out.println("Actual test running"); }

    @Test
    void two() { System.out.println("Actual test running"); }

    @AfterEach
    void afterEach() { System.out.println("After test clean up"); }

    @AfterAll
    static void afterAll() { System.out.println("After all test"); }
}
```

```text
Before all test
Test obj is created before test method     <- object 1
Before test
Actual test running
After test clean up
Test obj is created before test method     <- object 2
Before test
Actual test running
After test clean up
After all test
```

This is the same order as on the lecturer's console. Two things to see:

- JUnit creates a **new object for every test method**.
- `@BeforeAll` runs **before any object exists**. That is why it must be `static`.

`@AfterEach` runs even if the test failed, like `finally`.

### Typical use

```java
class CalculatorTest {
    private Calculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new Calculator();
    }

    @Test
    void divides() {
        assertEquals(5, calculator.divide(10, 2));
    }
}
```

## 14. @TestInstance

It decides how many test objects JUnit creates.

| | `PER_METHOD` (default) | `PER_CLASS` |
|---|---|---|
| Objects | One for each test | One for the whole class |
| Instance variables | Start fresh in each test | Are **shared** between tests |
| `@BeforeAll`, `@AfterAll` | Must be `static` | Need not be `static` |

```java
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DatabaseTest {

    @BeforeAll
    void connect() { }      // no static
}
```

Without the annotation, a non-static `@BeforeAll` gives:

```text
@BeforeAll method 'void ...' must be static unless the test class is annotated
with @TestInstance(Lifecycle.PER_CLASS).
```

**Why is a new object the default?** Tests should not affect each other:

```java
class CounterTest {
    int count = 0;

    @Test void a() { count++; System.out.println(count); }   // 1
    @Test void b() { count++; System.out.println(count); }   // also 1
}
```

With `PER_CLASS`, the second test would see `2`, so its result would depend on which test ran first. Use `PER_CLASS` only when preparation is expensive.

## 15. Test Driven Development (TDD)

**Write the test first, then the code.**

```text
 RED       write a test, it fails because the code is missing
  |
 GREEN     write just enough code to pass
  |
 REFACTOR  make the code cleaner, tests stay green
  |
 repeat
```

**1. Red.** Write the test. It does not even compile, because `Shape` does not exist:

```java
class ShapeTest {
    @Test
    void squareArea() {
        assertEquals(16, new Shape().squareArea(4));
    }
}
```

**2. Green.** Write the code:

```java
public class Shape {
    public int squareArea(int side) {
        return side * side;
    }
}
```

**3. Refactor,** then write the next test, for example for a negative side.

The benefit: you think about the result before the code, and everything you write has a test.

## 16. More Useful Features

### assertAll

Normally a test stops at its first failed assertion. `assertAll` checks all of them:

```java
assertAll(
    () -> assertEquals("Navin", student.name()),
    () -> assertEquals(1, student.id())
);
```

```text
Multiple Failures (2 failures)
```

### Parameterized tests

One test with many inputs, like many test cases for one problem:

```java
@ParameterizedTest
@CsvSource({"1, 2, 3", "5, 5, 10", "-1, 1, 0"})
void adds(int a, int b, int sum) {
    assertEquals(sum, calculator.add(a, b));
}

@ParameterizedTest
@ValueSource(ints = {2, 4, 100})
void isEven(int n) {
    assertEquals(0, n % 2);
}
```

Each line counts as a separate test. Use `@ParameterizedTest` **instead of** `@Test`. The imports are from `org.junit.jupiter.params`.

### Other annotations

| Annotation | Use |
|---|---|
| `@DisplayName("Divides two numbers")` | Readable name in the report |
| `@Disabled("not ready")` | Skip the test |
| `@RepeatedTest(3)` | Run it 3 times |
| `@Nested` | Group tests in an inner class |
| `@Tag("slow")` | Group tests, then run `mvn test -Dgroups=slow` |
| `@Timeout(2)` | Fail after 2 seconds |
| `@TestMethodOrder`, `@Order(1)` | Fix the order of tests. Unit tests should not need it |

**Assumptions** skip a test when a condition is not true: `assumeTrue(System.getenv("CI") != null)`.

### Running old JUnit 4 tests

Add the Vintage engine next to Jupiter. Old and new tests then run together:

```xml
<dependency>
  <groupId>org.junit.vintage</groupId>
  <artifactId>junit-vintage-engine</artifactId>
  <version>6.1.3</version>
  <scope>test</scope>
</dependency>
```

It is meant to help you move to Jupiter. Write new tests with Jupiter.

### In the lecturer's later projects

Spring Initializr creates one test class in every project:

```java
@SpringBootTest
class ApiGatewayApplicationTests {

    @Test
    void contextLoads() { }
}
```

The method is empty on purpose. `@SpringBootTest` starts the whole Spring application, so the test fails if it cannot start. This is an integration test.

When a class needs a database or another service, developers use **Mockito** to make a fake one, called a **mock**. Mockito, `@WebMvcTest`, `@DataJpaTest` and `@SpringBootTest` are covered with a tested project in [32_training_module_extras.md §15](32_training_module_extras.md).

## 17. Reading JUnit's Own Source

Ctrl + click on `@Test` or `assertEquals` in VS Code, as you did with Java's classes.

| File | Since | What to see |
|---|---|---|
| `Test.java` | 5.0 | The rules for test methods. `@Target` allows it on methods, `@Retention(RUNTIME)` lets JUnit find it while running |
| `Assertions.java` | 5.0 | All `public static` methods. `assertEquals` has many overloads, one set for each type |
| `BeforeAll.java`, `BeforeEach.java` | 5.0 | Rules for lifecycle methods |
| `TestInstance.java` | 5.0 | The enum `Lifecycle` with `PER_METHOD` and `PER_CLASS` |
| `TestMethodOrder.java` | 5.4 | Ordering tests |
| `Timeout.java` | 5.5 | Time limit with an annotation |
| `Executable.java` | 5.0 | Functional interface with `execute()` |

JUnit finds your tests with **reflection**: it looks for methods with `@Test` while the program runs. This is the custom annotation idea from Core Java in real use.

## 18. Writing Good Tests

- Test **one behaviour** in each test.
- Use a name that says what should happen: `divideByZeroThrowsException`.
- Tests must not depend on each other or on their order.
- Test the edges: `0`, negative, empty, `null`, very large. You know these from competitive programming.
- Keep them fast. Unit tests should not need a network or database.
- When you find a bug, first write a test that fails because of it, then fix it.
- Before trusting a new test, see it fail once.

## Quick Revision

| Term | One line |
|---|---|
| Unit | Smallest part tested alone, usually a method |
| Unit testing | Done by the developer while writing code |
| JUnit 5 | Platform + Jupiter + Vintage, not JUnit 4 with additions |
| Platform | Finds and starts tests, used by IDEs and Maven |
| Jupiter | API and engine for new tests |
| Vintage | Runs JUnit 3 and 4 tests |
| `@Test` | Marks a test method: not private, not static, returns nothing |
| Assertion | Static method that compares expected and actual |
| `assertEquals(exp, act)` | Equal values, expected first |
| `assertArrayEquals` | Same length, elements and order |
| Lazy message | `() -> "text"`: built only when the test fails |
| `fail()` | Fails the test directly |
| `assertThrows` | Passes when the exception is thrown, returns it |
| `assertTimeout` | Fails when too slow, but waits for the code to end |
| `@BeforeEach`, `@AfterEach` | Around every test |
| `@BeforeAll`, `@AfterAll` | Once for the class, static by default |
| `@TestInstance` | One object per test (default) or per class |
| TDD | Test first, then code: red, green, refactor |
| Failure / error | Wrong assertion / unexpected exception |

## Check Yourself

1. What is the difference between testing and unit testing?
2. What are the three main parts of JUnit 5?
3. Which part runs old JUnit 4 tests?
4. From which package do you import `@Test`?
5. What happens to a `private` method with `@Test`?
6. In `assertEquals(a, b)`, which one is the expected value?
7. Which three things does `assertArrayEquals` check?
8. Why does `assertEquals` fail for two arrays with the same content?
9. Why write the message as `() -> "..."`?
10. Why does `assertThrows` need a lambda?
11. Does `assertThrows(RuntimeException.class, ...)` pass for an `ArithmeticException`?
12. What is the difference between `assertTimeout` and `assertTimeoutPreemptively`?
13. A class has 3 tests. How often do `@BeforeAll` and `@BeforeEach` run?
14. Why must `@BeforeAll` be static by default?
15. How can you avoid `static` there?
16. What are the three steps of TDD?
17. Maven says `Tests run: 0`. Name two possible reasons.
18. How do you compare two `double` values?

<details>
<summary>Answers</summary>

1. Testing checks the whole application and is done by test engineers. Unit testing checks one small part and is done by the developer.
2. Platform, Jupiter and Vintage.
3. Vintage.
4. `org.junit.jupiter.api`.
5. JUnit shows a warning and does not run it.
6. The first one.
7. Number of elements, the elements, and their order.
8. Arrays do not override `equals()`, so only the same object is equal.
9. It is built only when the test fails. This is lazy evaluation.
10. So that JUnit can run the code itself and catch the exception.
11. Yes, subclasses are accepted. `assertThrowsExactly` would fail.
12. The first waits until the code ends. The second stops it when the time is over.
13. `@BeforeAll` once, `@BeforeEach` 3 times.
14. It runs before any test object exists.
15. Put `@TestInstance(TestInstance.Lifecycle.PER_CLASS)` on the class.
16. Red, green, refactor.
17. The class name does not end in `Test`, the methods are private or static, `@Test` is missing, or it was imported from another JUnit version.
18. With a delta: `assertEquals(0.3, x, 0.0001)`.

</details>
