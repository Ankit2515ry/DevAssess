# Gradle

- **Video:** [starts at 15:42:13](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=56533s)
- **Reference:** [docs.gradle.org](https://docs.gradle.org/current/userguide/userguide.html) (the repos linked in the video all use Maven, not Gradle)
- **Tested with:** Gradle 9.9.4 and JDK 25 on Windows 11. The Linux install commands were not run here.

Read [02_maven.md](02_maven.md) first. Most ideas are the same, so these notes focus on what changes.

## 1. What Is Gradle

**Gradle** is a build tool, like Maven. It compiles, tests, packages and downloads libraries.

The main difference is the build file:

- Maven uses **XML**, which only describes the project.
- Gradle uses **code**, so the build file can also contain logic, such as `if` and loops.

| Build file | Language (DSL) |
|---|---|
| `build.gradle` | Groovy. The lecturer uses this one |
| `build.gradle.kts` | Kotlin |

**DSL** means Domain Specific Language: a small language made for one job, here for describing builds. Both DSLs do the same work.

**What carries over from Maven:** the `src/main/java` and `src/test/java` folders, the group, name and version coordinates, and the libraries on Maven Central.

Gradle is also the standard build tool for Android apps.

## 2. Installing Gradle

You need a JDK first (`java -version`).

### Windows

1. Open <https://gradle.org/releases/> and download the **binary-only** ZIP (`gradle-9.9.4-bin.zip`).
2. Extract it, for example to `C:\`.
3. Open **Edit the system environment variables** → **Environment Variables** and add the `bin` folder to **Path**:
   `C:\gradle-9.9.4-bin\gradle-9.9.4\bin`
4. Reopen the terminal and VS Code, then check:

```powershell
gradle -v
```

```text
Gradle 9.9.4
Launcher JVM:  25.0.5.1 (Oracle Corporation 25.0.5.1+4-LTS-20)
```

Or use Chocolatey in an administrator terminal: `choco install gradle`.

### Linux and AWS EC2

The official way is SDKMAN, which installs Java tools:

```bash
curl -s "https://get.sdkman.io" | bash      # needs zip and unzip
# open a new terminal, then:
sdk install gradle
gradle -v
```

Or use the ZIP:

```bash
wget https://services.gradle.org/distributions/gradle-9.9.4-bin.zip
sudo mkdir -p /opt/gradle
sudo unzip -d /opt/gradle gradle-9.9.4-bin.zip
export PATH=$PATH:/opt/gradle/gradle-9.9.4/bin
```

`apt install gradle` often gives a very old version. An old Gradle does not run on a new Java, so check `gradle -v`.

Many developers never install Gradle, because of the **wrapper** (section 5).

## 3. Creating a Project: gradle init

Maven uses archetypes. Gradle uses `gradle init`. Unlike Maven, it does **not** create the folder, so make it first:

```bash
mkdir telusko-app
cd telusko-app
gradle init
```

These commands are the same in Linux, Command Prompt and PowerShell. Gradle then asks questions:

| Question about | Choose |
|---|---|
| Type of build | Application |
| Language | Java |
| Java version | `25`, or the version you have |
| Project name | Press Enter for the folder name |
| Structure | Single application project |
| **Build script DSL** | **Groovy**. Kotlin is the default, and then your files end in `.kts` and look different from the lecturer's |
| Test framework | JUnit Jupiter (this is JUnit 5 or newer) |
| New APIs | no |

### Without questions

Like `-DinteractiveMode=false` in Maven, you can give all the answers in one command:

```bash
gradle init --type java-application --dsl groovy --package com.telusko --project-name telusko-app --test-framework junit-jupiter --java-version 25 --no-split-project --no-incubating
```

| Maven archetype | `gradle init` |
|---|---|
| `-DarchetypeArtifactId=maven-archetype-quickstart` | `--type java-application` |
| `-DgroupId=com.telusko` | `--package com.telusko` |
| `-DartifactId=telusko-app` | `--project-name telusko-app` |

`--type basic` creates only the Gradle files, without any Java code.

## 4. Project Structure

The lecturer's diagram:

```text
my-project/
├── build.gradle            # Main Gradle build script
├── settings.gradle         # Project name and list of subprojects
├── gradlew                 # Wrapper script (Linux/Mac)
├── gradlew.bat             # Wrapper script (Windows)
├── gradle/
│   └── wrapper/            # Wrapper files, hold the Gradle version
├── src/
│   ├── main/
│   │   ├── java/           # Your Java source code
│   │   └── resources/      # Configs, properties, static files
│   └── test/
│       ├── java/           # Unit test code
│       └── resources/      # Files only the tests need
└── build/                  # Generated output (classes, jars)
```

| Gradle | Same as in Maven |
|---|---|
| `build.gradle` | `pom.xml` |
| `build/` | `target/` |
| `gradlew`, `gradlew.bat` | `mvnw`, `mvnw.cmd` |
| `build/libs/*.jar` | `target/*.jar` |

### What gradle init really creates

With the **application** type, your code is one folder deeper, in `app`:

```text
telusko-app/
├── settings.gradle         # contains include('app')
├── gradle.properties
├── gradlew, gradlew.bat
├── gradle/
│   ├── libs.versions.toml  # library versions (section 8)
│   └── wrapper/
└── app/
    ├── build.gradle        <- edit this one
    └── src/main/java/com/telusko/App.java
```

It is ready for more modules later. The output goes to `app/build`. Spring Initializr creates the simple layout from the diagram, without `app`.

### settings.gradle

```groovy
rootProject.name = 'my-project'
```

The diagram says "if needed", but you should always have it. It gives the project its name, which is also the JAR's name. It marks the top folder of the build too.

### .gitignore

Ignore `build/` and `.gradle/`. **Do** commit `gradlew`, `gradlew.bat` and the `gradle/` folder.

## 5. Gradle Wrapper

The **wrapper** lets anyone build your project **without installing Gradle**. It also makes everyone use the **same version**.

```text
./gradlew build
      |
reads gradle/wrapper/gradle-wrapper.properties   ->  needs Gradle 9.9.4
      |
already downloaded?  --no-->  downloads it into .gradle in your home folder
      |
runs the build with that version
```

| | Linux | Command Prompt | PowerShell |
|---|---|---|---|
| Installed Gradle | `gradle build` | `gradle build` | `gradle build` |
| **Wrapper** | `./gradlew build` | `gradlew build` | `.\gradlew build` |

**Use the wrapper** in any project that has one. You need the installed `gradle` only to create new projects or add a wrapper.

| File | Work |
|---|---|
| `gradlew` | Script for Linux and Mac |
| `gradlew.bat` | Script for Windows |
| `gradle/wrapper/gradle-wrapper.jar` | Small program that downloads Gradle |
| `gradle/wrapper/gradle-wrapper.properties` | Holds the version, in `distributionUrl` |

Add a wrapper, or change its version:

```bash
gradle wrapper --gradle-version 9.9.4
```

This works the same in all terminals, without quotes.

On Linux, `Permission denied` is fixed with `chmod +x gradlew`.

## 6. build.gradle Explained

The script from the slide, for a Spring Boot project:

```groovy
plugins {
    id 'org.springframework.boot' version '3.4.3'
    id 'io.spring.dependency-management' version '1.1.6'
    id 'java'
}

group = 'com.telusko'
version = '0.0.1-SNAPSHOT'

java {
    sourceCompatibility = '17'
}

repositories {
    mavenCentral()
}

dependencies {
    implementation 'org.springframework.boot:spring-boot-starter-web'
    testImplementation 'org.springframework.boot:spring-boot-starter-test'
}

tasks.test {
    useJUnitPlatform()
}
```

The Spring Boot version is hidden on the slide. `3.4.3` is the version used here for testing, and the script builds with it.

| Part | Meaning | In Maven |
|---|---|---|
| `plugins { }` | Adds abilities to the build | `<plugins>` |
| `id 'java'` | Adds `compileJava`, `test`, `jar`. Built in, so no version | Always there |
| `id 'org.springframework.boot'` | Runs and packages Spring Boot apps | `spring-boot-maven-plugin` |
| `id 'io.spring.dependency-management'` | Sets the library versions, so you write none | `spring-boot-starter-parent` |
| `group` | Organisation | `<groupId>` |
| `version` | Project version | `<version>` |
| `rootProject.name` in `settings.gradle` | Project name | `<artifactId>` |
| `sourceCompatibility = '17'` | Your code may use Java up to 17 | `maven.compiler.source` |
| `repositories { mavenCentral() }` | Where to download from | Automatic in Maven |
| `dependencies { }` | Libraries | `<dependencies>` |
| `useJUnitPlatform()` | Run tests with JUnit 5 or newer | Automatic in Maven |

**In Gradle you must write `repositories`.** Without it you get `Cannot resolve external dependency ... because no repositories are defined`.

### The syntax

It looks like settings, but it is Groovy code:

- `plugins { ... }` calls a method and passes a block of code. The block is a **closure**, similar to a Java lambda.
- `implementation 'x'` is the method call `implementation('x')`. Groovy lets you leave out the brackets.
- Strings can use single or double quotes. Semicolons are not needed.

### sourceCompatibility or toolchain?

Newer projects use a **toolchain** instead:

```groovy
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}
```

| | Meaning |
|---|---|
| `sourceCompatibility = '17'` | Use the JDK you have, but accept only Java 17 code. Works with JDK 25 |
| `toolchain` with `17` | Find a real **JDK 17** and compile with it. Fails if you do not have one |

## 7. Tasks

Maven has phases. Gradle has **tasks**. A task is one piece of work, and it can depend on other tasks.

| Task | What it does | Maven |
|---|---|---|
| `gradle tasks` | Lists the tasks of the project | - |
| `gradle compileJava` | Compiles your code | `mvn compile` |
| `gradle test` | Compiles and runs the tests | `mvn test` |
| `gradle jar` | Builds the JAR, **without** running tests | - |
| `gradle assemble` | Builds all output, **without** running tests | `mvn package -DskipTests` |
| `gradle build` | Compiles, tests and packages | `mvn package` |
| `gradle clean` | Deletes `build/` | `mvn clean` |
| `gradle clean build` | Fresh build | `mvn clean package` |
| `gradle run` | Runs your `main` (needs the `application` plugin) | `mvn exec:java` |
| `gradle dependencies` | Shows the dependency tree | `mvn dependency:tree` |
| `gradle publishToMavenLocal` | Copies to `.m2` (needs the `maven-publish` plugin) | `mvn install` |

With the `app` layout, use `gradle :app:dependencies`. `:app:` means "the task in the subproject app".

### Task graph

Run `gradle build` and Gradle finds which tasks it needs:

```text
compileJava -> classes -> jar -> assemble --+
                  |                         +--> build
                  +-> compileTestJava -> test -> check --+
```

```text
> Task :compileJava
> Task :classes
> Task :jar
> Task :assemble
> Task :compileTestJava
> Task :test
> Task :check
> Task :build
BUILD SUCCESSFUL in 3s
```

**C++ comparison:** this is the same idea as targets in a `Makefile`. In competitive programming terms, tasks are a directed acyclic graph, and Gradle runs them in topological order.

In this output the JAR is built **before** the tests run. In Maven, tests always come first. `gradle build` still fails if a test fails, but a JAR can be left in `build/libs`.

### UP-TO-DATE

Run `gradle build` again without changing anything:

```text
> Task :compileJava UP-TO-DATE
> Task :test UP-TO-DATE
BUILD SUCCESSFUL in 963ms
```

Gradle compares inputs and outputs, and skips work that is already done. This is called an **incremental build**. So `clean` is needed less often than in Maven.

### Your own task

This is where code in the build file helps:

```groovy
tasks.register('hello') {
    group = 'telusko'
    description = 'Prints a message'
    doLast {
        println 'Hello from Gradle'
    }
}
```

```bash
gradle -q hello        # Hello from Gradle
```

`-q` means quiet: show only your output. `doLast` holds what runs when the task runs. Code outside `doLast` sets the task up.

### Useful options

| Option | Meaning |
|---|---|
| `gradle build -x test` | Build without tests |
| `gradle build --offline` | Use only downloaded libraries |
| `gradle build --refresh-dependencies` | Check the libraries again |
| `gradle build --info` or `--stacktrace` | More details about an error |
| `gradle --stop` | Stop the daemon |

The **daemon** is a Gradle process that stays in the background, so the next build starts faster.

## 8. Dependencies in Gradle

One line instead of five:

```xml
<dependency>
  <groupId>com.google.code.gson</groupId>
  <artifactId>gson</artifactId>
  <version>2.15.0</version>
</dependency>
```

```groovy
implementation 'com.google.code.gson:gson:2.15.0'
//              group                :name:version
```

On <https://mvnrepository.com>, open a version and copy from the **Gradle** tab.

### Configurations

The word before the library says when it is needed, like `<scope>` in Maven:

| Gradle | Maven scope | Use |
|---|---|---|
| `implementation` | `compile` | Normal library |
| `testImplementation` | `test` | Only for tests |
| `compileOnly` | `provided` | Needed to compile, supplied by someone else when running |
| `runtimeOnly` | `runtime` | Only while running, such as a JDBC driver |
| `testRuntimeOnly` | - | Only while running tests |
| `annotationProcessor` | - | Tools that run during compiling, such as Lombok |
| `api` | `compile` | Like `implementation`, but projects that use yours can also use it. Needs the `java-library` plugin |

Old tutorials write `compile '...'`. That was **removed** in Gradle 7. Use `implementation`.

### A complete small project

`settings.gradle`:

```groovy
rootProject.name = 'my-project'
```

`build.gradle`:

```groovy
plugins {
    id 'java'
    id 'application'
}

group = 'com.telusko'
version = '1.0-SNAPSHOT'

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation 'com.google.code.gson:gson:2.15.0'
    testImplementation 'org.junit.jupiter:junit-jupiter:6.0.1'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}

application {
    mainClass = 'com.telusko.App'
}

tasks.named('test') {
    useJUnitPlatform()
}
```

With the `App.java` that uses Gson from [02_maven.md](02_maven.md) section 13:

```bash
gradle -q run          # {"id":1,"name":"Navin"}
```

`tasks.named('test')` and the slide's `tasks.test` set up the same task.

**Two lines that are easy to forget:**

| Missing | Error |
|---|---|
| `junit-platform-launcher` | `Failed to load JUnit Platform` |
| `useJUnitPlatform()` | `the test task did not discover any tests to execute` |

### Running the JAR

`java -jar build/libs/my-project-1.0-SNAPSHOT.jar` says `no main manifest attribute`, as in Maven. Add this to `build.gradle`:

```groovy
tasks.named('jar') {
    manifest {
        attributes 'Main-Class': 'com.telusko.App'
    }
}
```

That finds your class, but Gson is still not inside the JAR. The easier way is the `application` plugin:

```bash
gradle installDist
```

It creates `build/install/my-project` with your JAR, all libraries and start scripts in `bin`. On Windows run `build\install\my-project\bin\my-project.bat`.

### Version catalog

`gradle init` puts versions in `gradle/libs.versions.toml`:

```toml
[versions]
guava = "33.7.2-jre"

[libraries]
guava = { module = "com.google.guava:guava", version.ref = "guava" }
```

```groovy
implementation libs.guava
```

It is the same idea as `<properties>` in Maven: all versions in one place. Writing the full `'group:name:version'` also works.

### Where libraries are stored

| | Linux | Windows |
|---|---|---|
| Maven | `~/.m2/repository` | `C:\Users\<you>\.m2\repository` |
| Gradle | `~/.gradle/caches` | `C:\Users\<you>\.gradle\caches` |

They are separate, so each tool downloads its own copy. Gradle looks in `.m2` only if you add `mavenLocal()` to `repositories`.

## 9. Spring Boot with Gradle

On [start.spring.io](https://start.spring.io) choose **Project: Gradle - Groovy**, Group `com.telusko`, and add **Spring Web**.

**Choose the Java version you have installed (25).** If you keep 17 and have only JDK 25, the build fails, because the project uses a toolchain:

```text
Cannot find a Java installation on your machine matching: {languageVersion=17, ...}
```

The fix is `JavaLanguageVersion.of(25)` in `build.gradle`.

| Job | Linux | PowerShell |
|---|---|---|
| Run | `./gradlew bootRun` | `.\gradlew bootRun` |
| Build | `./gradlew build` | `.\gradlew build` |
| Run the JAR | `java -jar build/libs/demo-0.0.1-SNAPSHOT.jar` | same |

In Command Prompt use `gradlew bootRun`. Press `Ctrl + C` to stop.

`build/libs` has two files:

| File | Contains |
|---|---|
| `demo-0.0.1-SNAPSHOT.jar` | Everything, about 20 MB. **Run this one** |
| `demo-0.0.1-SNAPSHOT-plain.jar` | Only your classes, 1.5 KB |

## 10. Multi-Project Build

Maven uses `<modules>`. Gradle lists the parts in `settings.gradle`:

```groovy
rootProject.name = 'shop'
include 'core', 'app'
```

In `app/build.gradle`, use the other part:

```groovy
dependencies {
    implementation project(':core')
}
```

## 11. From Maven to Gradle

In a folder that has a `pom.xml`, run `gradle init`. Gradle finds the file and offers to create the Gradle files from it, or use:

```bash
gradle init --type pom --dsl groovy
```

Your `pom.xml` stays there. Check the result, because special plugin settings may need to be written by hand.

## 12. Gradle and Maven Compared

| | Maven | Gradle |
|---|---|---|
| Build file | `pom.xml` | `build.gradle` (Groovy) or `build.gradle.kts` (Kotlin) |
| Style | XML, describes the project | Code, can contain logic |
| Length | Long | Short |
| Work is split into | Fixed lifecycle phases | Tasks in a graph |
| Create a project | `mvn archetype:generate` | `gradle init` |
| Build | `mvn clean package` | `gradle build` |
| Output folder | `target/` | `build/` |
| Repeated builds | Runs most steps again | Skips unchanged tasks, uses a daemon |
| Your own build step | Write or add a plugin | A few lines in the build file |
| Maven Central | Used automatically | You write `mavenCentral()` |
| Local storage | `.m2/repository` | `.gradle/caches` |
| Wrapper | `mvnw` | `gradlew` |
| Learning | Easier, every project looks the same | Harder, every build can be different |
| Upgrades | Old poms usually keep working | Major versions remove old syntax |
| Common in | Enterprise Java, Spring | Android, large projects, Spring |

### Which one to choose?

- **Follow the project.** If it has `pom.xml`, use Maven. If it has `build.gradle`, use Gradle. Do not keep both.
- **Choose Maven** for a simple, predictable build.
- **Choose Gradle** for Android, very large projects where build time matters, or builds with special steps.
- **For this course, use Maven.** All the lecturer's later Spring projects use it. You mainly need to be able to read a `build.gradle`.

## 13. Solving Gradle Problems

Read the part under **What went wrong**.

| Message | Reason and fix |
|---|---|
| `gradle` is not recognized | Check `Path`, reopen VS Code, or use the wrapper |
| `does not contain a Gradle build` | Wrong folder. `cd` to the one with `settings.gradle` |
| `no repositories are defined` | Add `repositories { mavenCentral() }` |
| `Could not find com.google...` | Wrong name or version |
| `Cannot find a Java installation` | The toolchain asks for a JDK you do not have |
| `Unsupported class file major version` | This Gradle is too old for your Java. Change the version in the wrapper |
| `Failed to load JUnit Platform` | Add `junit-platform-launcher` |
| `There were failing tests` | Open `build/reports/tests/test/index.html` |
| `Deprecated Gradle features were used` | Only a warning. The build still works |
| `Task 'x' not found` | Check the name with `gradle tasks` |

## Quick Revision

| Term | One line |
|---|---|
| Gradle | Build tool whose build file is code |
| DSL | Language of the build file: Groovy or Kotlin |
| `build.gradle` | Main build script, like `pom.xml` |
| `settings.gradle` | Project name and subprojects |
| `gradle init` | Creates a project in the current folder |
| Wrapper (`gradlew`) | Runs the project's Gradle version without installing Gradle |
| Task | One piece of work, such as `compileJava` |
| Task graph | Order of tasks, based on what each one needs |
| `gradle build` | Compiles, tests and packages |
| `gradle clean` | Deletes `build/` |
| `gradle run` / `bootRun` | Runs a Java app / a Spring Boot app |
| UP-TO-DATE | Skipped, because nothing changed |
| Daemon | Background process that makes builds start faster |
| `implementation` | Normal dependency |
| `testImplementation` | Dependency only for tests |
| `mavenCentral()` | Download libraries from Maven Central |
| `useJUnitPlatform()` | Run tests with JUnit 5 or newer |
| Toolchain | The JDK version the project must be compiled with |
| Version catalog | `libs.versions.toml`: all versions in one place |

## Check Yourself

1. What is the main difference between `pom.xml` and `build.gradle`?
2. Which files are the same as `pom.xml`, `target/` and `mvnw`?
3. What does `settings.gradle` do?
4. `gradle init` gave you `build.gradle.kts`. Why?
5. Why use `gradlew` and not `gradle`?
6. Where is the wrapper's Gradle version written?
7. Which files of the wrapper go to Git?
8. Write Gson 2.15.0 as a Gradle dependency.
9. What is the Gradle word for Maven's `test` scope?
10. What happens if you leave out `repositories`?
11. What does `UP-TO-DATE` mean?
12. How do you build without running the tests?
13. What is the difference between `gradle jar` and `gradle build`?
14. Why can a Java 17 Spring Initializr project fail on a computer with only JDK 25?
15. Which file in `build/libs` do you run for Spring Boot?
16. Which tool should you use in a project that has a `pom.xml`?

<details>
<summary>Answers</summary>

1. `pom.xml` is XML that describes the project. `build.gradle` is code and can contain logic.
2. `build.gradle`, `build/` and `gradlew`.
3. It gives the project its name and lists its subprojects.
4. Kotlin is the default DSL. Choose Groovy, or use `--dsl groovy`.
5. It uses the exact version the project needs, and works without installing Gradle.
6. In `gradle/wrapper/gradle-wrapper.properties`, in `distributionUrl`.
7. All of them: `gradlew`, `gradlew.bat` and the `gradle/wrapper` folder.
8. `implementation 'com.google.code.gson:gson:2.15.0'`
9. `testImplementation`.
10. Gradle cannot download libraries: `no repositories are defined`.
11. Nothing changed since the last run, so the task was skipped.
12. `gradle build -x test`, or `gradle assemble`.
13. `jar` only compiles and makes the JAR. `build` also runs the tests.
14. It uses a toolchain, which needs a real JDK 17. Change it to 25.
15. The one without `-plain`.
16. Maven.

</details>
