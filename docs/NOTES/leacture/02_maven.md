# Maven

- **Video:** [starts at 13:32:51](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=48771s)
- **Reference:** [maven.apache.org](https://maven.apache.org/guides/) and the `pom.xml` files in the lecturer's Spring and Hibernate repos (section 19)
- **Tested with:** Maven 3.10.3 and JDK 25 on Windows 11. The Linux commands are standard ones and were not run here.

## 1. Why We Need a Build Tool

Turning source code into something you can ship takes several steps:

```text
 Source Code  --compile-->  Byte Code  --test-->  Unit Test  --package-->  Build
   .java                     .class               JUnit 5                 /     \
                                                                       .jar    .war
```

Without a tool, you do each step by hand:

```bash
javac -d out src/com/telusko/App.java      # compile
java -cp "out;junit.jar" ...               # run the tests
jar cf app.jar -C out .                    # package
```

You would also download every library yourself, and every library that library needs.

**Maven** is a **build tool**. It gives you three things:

| Maven gives you | Meaning |
|---|---|
| Automated build | One command compiles, tests and packages |
| Standard project structure | Every Maven project has the same folders |
| Dependency management | You write the library's name, Maven downloads it |

**C++ comparison:** Maven does the job of CMake (build) and vcpkg or Conan (libraries) together.

Maven does not replace `javac`. It calls the Java compiler for you, so you still need a JDK.

## 2. JAR and WAR Files

Both are ZIP files with a fixed layout inside.

| | JAR | WAR |
|---|---|---|
| Full name | Java ARchive | Web Application aRchive |
| Contains | `.class` files and resources | `.class` files, JSP/HTML, `WEB-INF/web.xml`, libraries |
| Used for | Normal apps and libraries | Web apps |
| Runs on | The JVM (`java` command) | A server such as Tomcat |

Spring Boot usually builds a **JAR** even for web apps, because it puts the Tomcat server inside the JAR.

## 3. Unit Test Cases

A **unit test** is a small piece of code that checks another small piece of code, usually one method.

- **JUnit 5** is the testing framework on the whiteboard. It has its own part: [04_junit.md](04_junit.md).
- Maven runs the tests **before** packaging. If a test fails, no JAR is built, so broken code is not shipped.

## 4. Installing Maven

Maven needs a JDK first. Maven 3.9 and 3.10 need JDK 8 or newer.

### Windows (local)

1. Open <https://maven.apache.org/download.cgi> and download the **Binary zip archive** (`apache-maven-3.10.3-bin.zip`), not the source one.
2. Extract it, for example to `C:\`.
3. Press the Windows key and search **Edit the system environment variables** → **Environment Variables**.
4. Edit **Path** and add Maven's `bin` folder:
   `C:\apache-maven-3.10.3-bin\apache-maven-3.10.3\bin`
5. Add a new variable `JAVA_HOME` with the JDK folder, **without** `bin`:
   `C:\Program Files\Java\jdk-25.0.5.1`
6. Close and reopen the terminal (and VS Code), then check:

```powershell
mvn -v
```

```text
Apache Maven 3.10.3
Maven home: C:\apache-maven-3.10.3-bin\apache-maven-3.10.3
Java version: 25.0.5.1, vendor: Oracle Corporation
```

Maven can also find Java through `Path`, so it may work without `JAVA_HOME`. Set it anyway, because other tools look for it.

### Linux (local)

```bash
sudo apt update
sudo apt install default-jdk maven     # Ubuntu, Debian
sudo dnf install maven                 # Fedora and similar
mvn -v
```

### AWS (EC2)

An EC2 instance is a Linux computer you rent from Amazon. After you connect to it, you install Maven as on any Linux machine:

```bash
ssh -i my-key.pem ec2-user@<public-ip>   # user is "ubuntu" on an Ubuntu instance
sudo dnf install maven                   # Amazon Linux 2023 (older ones use yum)
sudo apt install maven                   # Ubuntu instance
mvn -v
```

Package managers often give an **older** Maven or Java. Read the `mvn -v` output. If you need the newest one, use the archive:

```bash
tar xzvf apache-maven-3.10.3-bin.tar.gz
export PATH=$PWD/apache-maven-3.10.3/bin:$PATH    # only for this terminal
```

To keep it after logout, put an `export` line with the full folder path in `~/.bashrc`.

## 5. Terminal Commands for This Part

The lecturer uses Linux commands. On Windows you have two terminals, and they are not the same.

| Job | Linux | Command Prompt (cmd) | PowerShell |
|---|---|---|---|
| Show current folder | `pwd` | `cd` | `pwd` |
| List files | `ls` | `dir` | `ls` or `dir` |
| List with details | `ls -l` | `dir` | `ls` |
| Include hidden files | `ls -la` | `dir /a` | `ls -Force` |
| Enter a folder | `cd telusko-app` | `cd telusko-app` | `cd telusko-app` |
| Go up one folder | `cd ..` | `cd ..` | `cd ..` |
| Show all folders and files | `tree` or `find .` | `tree /f` | `tree /f` |
| Show a file | `cat pom.xml` | `type pom.xml` | `cat pom.xml` |
| Edit a file | `vi pom.xml` | `notepad pom.xml` | `notepad pom.xml` |
| Open in VS Code | `code pom.xml` | `code pom.xml` | `code pom.xml` |
| Make a folder | `mkdir demo` | `mkdir demo` | `mkdir demo` |
| Delete a file | `rm a.txt` | `del a.txt` | `rm a.txt` |
| Delete a folder | `rm -r demo` | `rmdir /s demo` | `rm -Recurse demo` |
| Clear the screen | `clear` | `cls` | `clear` or `cls` |
| Which program runs? | `which mvn` | `where mvn` | `Get-Command mvn` |
| Continue on next line | `\` | `^` | `` ` `` |

`ls -l` gives an error in PowerShell, because PowerShell's `ls` has different options. Use plain `ls`.

**The `mvn` commands themselves are the same everywhere.** Only quoting differs (section 6).

### Using vi

`vi` is a text editor inside the Linux terminal. It starts in command mode, so typing does not insert text at first.

| Key | What it does |
|---|---|
| `i` | Start typing (insert mode) |
| `Esc` | Back to command mode |
| `:wq` then Enter | Save and quit |
| `:q!` then Enter | Quit without saving |
| `/junit` then Enter | Search for "junit" |
| `dd` | Delete the current line |

## 6. Creating a Simple Project

The lecturer's command:

```bash
mvn archetype:generate -DgroupId=com.telusko -DartifactId=telusko-app -DarchetypeArtifactId=maven-archetype-quickstart -DarchetypeVersion=1.0 -DinteractiveMode=false
```

On the slide it wraps onto a second line, but it is **one** command.

### What each part means

| Part | Meaning |
|---|---|
| `mvn` | Run Maven |
| `archetype:generate` | `plugin:goal`. The `archetype` plugin runs its `generate` goal, which creates a project |
| `-D` | Gives a value to a property: `-Dname=value` |
| `-DgroupId=com.telusko` | Who owns the project |
| `-DartifactId=telusko-app` | The project's name, also the folder name |
| `-DarchetypeArtifactId=maven-archetype-quickstart` | Which template to use: a simple Java app |
| `-DarchetypeVersion=1.0` | Version of the **template**, not of your project |
| `-DinteractiveMode=false` | Do not ask questions, use the values given |

Without `-DinteractiveMode=false`, Maven stops and asks you for any missing value and a confirmation.

### The command in each terminal

**Linux** (`\` continues the line):

```bash
mvn archetype:generate \
  -DgroupId=com.telusko \
  -DartifactId=telusko-app \
  -DarchetypeArtifactId=maven-archetype-quickstart \
  -DarchetypeVersion=1.0 \
  -DinteractiveMode=false
```

**Command Prompt** (`^` continues the line):

```bat
mvn archetype:generate ^
  -DgroupId=com.telusko ^
  -DartifactId=telusko-app ^
  -DarchetypeArtifactId=maven-archetype-quickstart ^
  -DarchetypeVersion=1.0 ^
  -DinteractiveMode=false
```

**PowerShell** (put quotes around every `-D` part):

```powershell
mvn archetype:generate "-DgroupId=com.telusko" "-DartifactId=telusko-app" "-DarchetypeArtifactId=maven-archetype-quickstart" "-DarchetypeVersion=1.0" "-DinteractiveMode=false"
```

### Why PowerShell needs quotes

VS Code on Windows normally opens PowerShell. Without quotes it splits `-DarchetypeVersion=1.0` at the dot into `-DarchetypeVersion=1` and `.0`. Maven then fails with a message that does not mention the real problem:

```text
[ERROR] The goal you specified requires a project to execute but there is no POM in this directory
```

### Running it twice

If the folder already exists, you get `Directory telusko-app already exists`. Delete the folder or use another `artifactId`.

## 7. Project Structure

```text
telusko-app/
├── pom.xml                          <- settings for Maven
└── src/
    ├── main/
    │   └── java/
    │       └── com/telusko/
    │           └── App.java         <- your code
    └── test/
        └── java/
            └── com/telusko/
                └── AppTest.java     <- tests for your code
```

| Path | What goes there |
|---|---|
| `pom.xml` | Project name, version, dependencies, settings |
| `src/main/java` | Application code |
| `src/main/resources` | Files that are not code, such as `application.properties`. Create it when you need it |
| `src/test/java` | Test code. It is **not** put in the JAR |
| `src/test/resources` | Files only the tests need |
| `target` | Everything Maven generates. It appears after the first build |

Package `com.telusko` becomes the folder `com/telusko`, as in Core Java.

This layout is fixed on purpose. Maven looks in `src/main/java` without being told, which is called **convention over configuration**. If you put code in another folder, Maven does not compile it.

Never edit files in `target`, and add `target/` to `.gitignore`, because Maven can always build it again.

## 8. pom.xml: How You Talk to Maven

**POM** means **Project Object Model**. You write **what** you need in `pom.xml`, and Maven works out how to do it. This is the file the quickstart template 1.0 creates:

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
  xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/maven-v4_0_0.xsd">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.telusko</groupId>
  <artifactId>telusko-app</artifactId>
  <packaging>jar</packaging>
  <version>1.0-SNAPSHOT</version>
  <name>telusko-app</name>
  <url>http://maven.apache.org</url>
  <dependencies>
    <dependency>
      <groupId>junit</groupId>
      <artifactId>junit</artifactId>
      <version>3.8.1</version>
      <scope>test</scope>
    </dependency>
  </dependencies>
</project>
```

| Tag | Meaning |
|---|---|
| `<project>` | Root tag. `xmlns` and `schemaLocation` let editors check the file |
| `<modelVersion>` | Version of the POM format, `4.0.0` for Maven 3. It is not your Maven version |
| `<groupId>`, `<artifactId>`, `<version>` | The project's identity |
| `<packaging>` | `jar` or `war` |
| `<name>`, `<url>` | Information for people |
| `<dependencies>` | Libraries the project needs |

Run `mvn` commands in the folder that contains `pom.xml`. Otherwise you get the "no POM in this directory" error.

### The super POM

The file is short because every POM inherits defaults from Maven's **super POM**, like every Java class extends `Object`. Section 17 shows how to see the full result.

## 9. Maven Terminologies

| Term | Meaning | Example |
|---|---|---|
| **Archetype** | A project template | `maven-archetype-quickstart` |
| **Group ID** | The organisation, written like a reversed domain | `com.telusko` |
| **Artifact ID** | The project's name | `telusko-app` |
| **Version** | Which release of the project | `1.0-SNAPSHOT` |
| **Packaging type** | What the build produces | `jar` (default), `war`, `pom` |
| **Artifact** | The file a build produces | `telusko-app-1.0-SNAPSHOT.jar` |
| **Dependency** | A library your project needs | JUnit |
| **Goal** | One task done by a plugin | `compiler:compile` |
| **Repository** | A place where artifacts are stored | Maven Central |

**Coordinates (GAV):** Group ID + Artifact ID + Version together identify one exact artifact in the world, like a postal address.

**SNAPSHOT** means "still being developed, may change". `1.0` without it is a release and should never change.

**`pom` packaging** is for a parent project that holds other projects and has no code of its own.

## 10. Build Commands

Run these inside the project folder:

```bash
cd telusko-app
```

| Command | What it does | Result |
|---|---|---|
| `mvn compile` | Compiles `src/main/java` | `target/classes` |
| `mvn test` | Compiles everything, runs the tests | `target/surefire-reports` |
| `mvn package` | All of the above, then builds the JAR or WAR | `target/telusko-app-1.0-SNAPSHOT.jar` |
| `mvn install` | All of the above, then copies the JAR to your local repository | Other projects on your computer can use it |
| `mvn clean` | Deletes `target` | No old files left |
| `mvn clean package` | Deletes `target`, then builds from zero | A fresh JAR |

The first run is slow because Maven downloads its plugins. Later runs use the saved copies.

### Fix this first: JUnit 3.8.1

With a current Maven, `mvn compile` works on the lecturer's project but `mvn test` and `mvn package` **fail**:

```text
[ERROR] ... maven-surefire-plugin:3.6.1:test ... The used JUnit Version 3.8.1 is not supported
anymore. Please update to version 4.12+
```

Template 1.0 is very old. Change the version in `pom.xml` and set your Java version:

```xml
  <properties>
    <maven.compiler.release>25</maven.compiler.release>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
  </properties>

  <dependencies>
    <dependency>
      <groupId>junit</groupId>
      <artifactId>junit</artifactId>
      <version>4.13.2</version>
      <scope>test</scope>
    </dependency>
  </dependencies>
```

`maven.compiler.release` matters too. Without it, Maven compiled this project as **Java 8**, so `var`, records and sealed classes would not compile. Use your JDK's version or lower.

**Other option:** create the project with `-DarchetypeVersion=1.5`. That template uses JUnit 5 and Java 17, and its tests pass without changes.

### Result after the fix

```text
[INFO] --- compiler:3.16.0:compile (default-compile) @ telusko-app ---
[INFO] --- surefire:3.6.1:test (default-test) @ telusko-app ---
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- jar:3.5.1:jar (default-jar) @ telusko-app ---
[INFO] Building jar: ...\target\telusko-app-1.0-SNAPSHOT.jar
[INFO] BUILD SUCCESS
```

Each `---` line is one plugin goal running.

### Run the program

```bash
java -cp target/classes com.telusko.App
java -cp target/telusko-app-1.0-SNAPSHOT.jar com.telusko.App
```

Both print `Hello World!`. `-cp` is the **classpath**: where Java looks for classes.

`java -jar target/telusko-app-1.0-SNAPSHOT.jar` fails with `no main manifest attribute`, because the JAR does not say which class has `main`. Spring Boot's plugin adds this for you later.

### When a test fails

Change `assertTrue( true )` to `assertTrue( false )` in `AppTest.java` and run `mvn clean package`. You get `Failures: 1`, `BUILD FAILURE` and **no JAR**. `mvn package -DskipTests` skips running the tests. Use it rarely, because the tests are there to protect you.

## 11. Goals, Phases and Lifecycle

People call `mvn compile` a goal, but there is a difference:

| | Phase | Goal |
|---|---|---|
| What | A **step** in the build | The actual **work**, done by a plugin |
| Written as | `compile` | `compiler:compile` (`plugin:goal`) |
| Runs earlier steps? | **Yes** | No |

A **lifecycle** is a fixed list of phases. The main phases of the **default** lifecycle, in order:

```text
validate -> compile -> test -> package -> verify -> install -> deploy
```

| Phase | Meaning |
|---|---|
| `validate` | Is the project correct and complete? |
| `compile` | Compile the code |
| `test` | Run unit tests |
| `package` | Build the JAR or WAR |
| `verify` | Run extra checks on the package |
| `install` | Copy it to the **local** repository |
| `deploy` | Copy it to a **remote** repository for the team |

**Running one phase runs every phase before it.** So `mvn package` already compiles and tests.

### The three lifecycles

| Lifecycle | Use | Main command |
|---|---|---|
| `default` | Builds your application. Used most | `mvn package` |
| `clean` | Deletes the `target/` directory | `mvn clean` |
| `site` | Generates documentation as web pages | `mvn site` |

They are separate, so `mvn package` does not clean. That is why you write `mvn clean package`: one phase from each of two lifecycles.

After `mvn site`, open `target/site/index.html` in a browser. It lists the project's information, dependencies and plugins.

### Where the work is written

Maven's tools are plugins, so you can read their documentation as you did with Java's source:

```bash
mvn help:describe -Dcmd=compile
```

In PowerShell, quote it: `mvn help:describe "-Dcmd=compile"`. It shows which plugin runs in each phase:

| Phase | Plugin goal |
|---|---|
| `compile` | `maven-compiler-plugin:compile` |
| `test` | `maven-surefire-plugin:test` |
| `package` | `maven-jar-plugin:jar` (or `maven-war-plugin:war`) |
| `install` | `maven-install-plugin:install` |
| `deploy` | `maven-deploy-plugin:deploy` |

## 12. Maven Repositories

A repository stores artifacts. There are three types:

| Repository | Where | Who uses it |
|---|---|---|
| **Local** | `.m2/repository` in your home folder | Only you |
| **Central** | <https://repo.maven.apache.org/maven2> on the internet | Everyone |
| **Remote** | A server such as Nexus or Artifactory | Usually one company |

Central is a remote repository too. It is just the one Maven knows by default.

The lecturer's diagram:

```text
   Maven Central Repo              Remote Repo (Nexus)
        ^    |                        /
     2. |    | 3.                    /
        |    v                      v
          Local Repo  <------------
        ^    |
     1. |    | 4.
        |    v
       Maven App (pom.xml)
```

1. Your app's `pom.xml` asks for a library, for example JUnit 4.13.2. Maven checks the **local** repository.
2. If it is not there, Maven asks **Central**, or a **remote** repository if one is set up.
3. The library is downloaded and **saved in local**.
4. Your app uses it **from local**. Next time, steps 2 and 3 are skipped.

So your app never uses Central directly. After the first download you can even build without internet (`mvn -o`).

Look at your local repository:

| Linux | Command Prompt | PowerShell |
|---|---|---|
| `ls ~/.m2/repository` | `dir %USERPROFILE%\.m2\repository` | `ls ~\.m2\repository` |

The folder path comes from the coordinates: `junit/junit/4.13.2/junit-4.13.2.jar`. The folder `.m2` appears after your first Maven command that downloads something.

To **search** for libraries in a browser, use <https://central.sonatype.com> or <https://mvnrepository.com>.

## 13. Dependencies

A **dependency** is a library your project needs. You add it inside `<dependencies>` in `pom.xml`.

### Example: adding Gson

Gson turns Java objects into JSON. Put this in `App.java`:

```java
package com.telusko;

import com.google.gson.Gson;

record Student(int id, String name) { }

public class App {
    public static void main(String[] args) {
        Gson gson = new Gson();
        System.out.println(gson.toJson(new Student(1, "Navin")));
    }
}
```

`mvn compile` fails, because the library is missing:

```text
[ERROR] App.java:[3,23] package com.google.gson does not exist
```

1. Search **gson** on <https://central.sonatype.com>.
2. Copy its Maven snippet.
3. Paste it **inside** the existing `<dependencies>`:

```xml
    <dependency>
      <groupId>com.google.code.gson</groupId>
      <artifactId>gson</artifactId>
      <version>2.13.2</version>
    </dependency>
```

4. Run `mvn compile` again. Maven downloads Gson and the build passes.

Run it:

```bash
mvn compile exec:java -Dexec.mainClass=com.telusko.App
```

```powershell
mvn compile exec:java "-Dexec.mainClass=com.telusko.App"
```

```text
{"id":1,"name":"Navin"}
```

`exec:java` puts the dependencies on the classpath. If you run `java -cp target/telusko-app-1.0-SNAPSHOT.jar com.telusko.App` instead, you get `NoClassDefFoundError: com/google/gson/Gson`, because a normal JAR contains only **your** classes.

### Transitive dependencies

You added one library, but that library needs others. Maven downloads those too:

```bash
mvn dependency:tree
```

```text
com.telusko:telusko-app:jar:1.0-SNAPSHOT
+- junit:junit:jar:4.13.2:test
|  \- org.hamcrest:hamcrest-core:jar:1.3:test
\- com.google.code.gson:gson:jar:2.13.2:compile
   \- com.google.errorprone:error_prone_annotations:jar:2.41.0:compile
```

`hamcrest-core` is a **transitive dependency**: JUnit needs it, you did not ask for it.

### Scope

`<scope>` says **when** the library is needed:

| Scope | Compile your code | Run tests | In the WAR | Example |
|---|---|---|---|---|
| `compile` (default) | Yes | Yes | Yes | Gson |
| `test` | No | Yes | No | JUnit |
| `provided` | Yes | Yes | No, the server has it | Servlet API |
| `runtime` | No | Yes | Yes | JDBC driver |

### Common errors

| Message | Reason |
|---|---|
| `package ... does not exist` | Dependency missing from `pom.xml` |
| `'dependencies.dependency.version' ... is missing` | You left out `<version>` |
| `Could not find artifact` / `Could not resolve dependencies` | Wrong name or version, or no internet |
| `Unknown lifecycle phase` | Spelling mistake in the command |

## 14. Maven Web App

Same command, with another template and name:

```bash
mvn archetype:generate -DgroupId=com.telusko -DartifactId=telusko-web-app -DarchetypeArtifactId=maven-archetype-webapp -DarchetypeVersion=1.0 -DinteractiveMode=false
```

PowerShell:

```powershell
mvn archetype:generate "-DgroupId=com.telusko" "-DartifactId=telusko-web-app" "-DarchetypeArtifactId=maven-archetype-webapp" "-DarchetypeVersion=1.0" "-DinteractiveMode=false"
```

| Part | Meaning |
|---|---|
| `mvn` | Run Maven |
| `archetype:generate` | Plugin `archetype`, goal `generate`: create a project from a template |
| `-DgroupId=com.telusko` | Organisation. It is written into `pom.xml` |
| `-DartifactId=telusko-web-app` | Project name: folder name, `pom.xml` and WAR name |
| `-DarchetypeArtifactId=maven-archetype-webapp` | **The important change:** the web app template |
| `-DarchetypeVersion=1.0` | Version of the template. 1.5 is newer |
| `-DinteractiveMode=false` | Ask no questions |

You may also add `-Dversion=2.0` (your project's version, default `1.0-SNAPSHOT`) and `-Dpackage=com.telusko.web` (Java package, default is the group ID).

Run it **outside** `telusko-app`, so one project is not created inside the other.

```text
telusko-web-app/
├── pom.xml
└── src/
    └── main/
        └── webapp/
            ├── index.jsp            <- the web page
            └── WEB-INF/
                └── web.xml          <- settings of the web app
```

| | `telusko-app` | `telusko-web-app` |
|---|---|---|
| Template | `maven-archetype-quickstart` | `maven-archetype-webapp` |
| `<packaging>` | `jar` | `war` |
| Special folder | `src/test/java` | `src/main/webapp` |
| `mvn package` creates | `telusko-app-1.0-SNAPSHOT.jar` | `telusko-web-app.war` |

The WAR has no version in its name because this `pom.xml` sets `<finalName>`:

```xml
  <build>
    <finalName>telusko-web-app</finalName>
  </build>
```

- The template has **no** `src/main/java`. Create it yourself when you write Java classes.
- `mvn clean package` works here even with JUnit 3.8.1, because there are no tests to run.
- Users cannot open files in `WEB-INF` directly from a browser.
- `java -jar` cannot run this WAR. A server such as Tomcat runs it. See [08_servlets_jsp.md](08_servlets_jsp.md).

## 15. Finding Dependencies in the Browser

The lecturer uses <https://mvnrepository.com>. It is a search website, not the place Maven downloads from. Your Maven downloads from Maven Central.

1. Open the site and search, for example `gson`.
2. Open the result and check the **group ID** (`com.google.code.gson`). Many libraries have similar names.
3. Click a version. Prefer a normal release and avoid names with `Beta`, `M1` or `RC`, which are test versions.
4. Copy the XML from the **Maven** tab. The **Gradle** tab is for the next topic.
5. Paste it inside `<dependencies>` in `pom.xml` and save.
6. In VS Code, accept the message that asks to synchronise the Java project, or run `mvn compile`.

The official alternative is <https://central.sonatype.com>. The lecturer's poms still have the site's comment above each copied dependency:

```xml
<!-- https://mvnrepository.com/artifact/org.postgresql/postgresql -->
<dependency>
    <groupId>org.postgresql</groupId>
    <artifactId>postgresql</artifactId>
    <version>42.7.4</version>
</dependency>
```

### Useful dependency commands

| Command | What it does |
|---|---|
| `mvn dependency:tree` | Shows all libraries, including transitive ones |
| `mvn dependency:analyze` | Finds declared but unused, and used but undeclared, libraries |
| `mvn versions:display-dependency-updates` | Shows newer versions, for example `gson 2.13.2 -> 2.15.0` |
| `mvn compile -U` | Checks the remote again after a failed download or for new snapshots |
| `mvn compile -o` | Offline: uses only the local repository |

### Two versions of one library

If two of your libraries need different versions of the same library, Maven keeps **one**: the one nearest to your project in the tree. If you declare the library yourself, your version is nearest, so it wins.

To remove a transitive dependency, use an **exclusion**:

```xml
<dependency>
  <groupId>junit</groupId>
  <artifactId>junit</artifactId>
  <version>4.13.2</version>
  <scope>test</scope>
  <exclusions>
    <exclusion>
      <groupId>org.hamcrest</groupId>
      <artifactId>hamcrest-core</artifactId>
    </exclusion>
  </exclusions>
</dependency>
```

This only shows the syntax. JUnit needs Hamcrest, so do not really exclude it.

## 16. Build and Plugins

Maven itself does very little. **Plugins do the work.** To change how the build works, write inside `<build>`.

| | `<dependencies>` | `<build><plugins>` |
|---|---|---|
| Used by | **Your code** | **Maven**, during the build |
| Example | Gson, JUnit | Compiler plugin, JAR plugin |

### Parts of a plugin

```xml
<build>
  <plugins>
    <plugin>
      <groupId>org.apache.maven.plugins</groupId>
      <artifactId>maven-jar-plugin</artifactId>
      <version>3.5.1</version>
      <configuration>
        <archive>
          <manifest>
            <mainClass>com.telusko.App</mainClass>
          </manifest>
        </archive>
      </configuration>
    </plugin>
  </plugins>
</build>
```

| Tag | Meaning |
|---|---|
| `<groupId>`, `<artifactId>`, `<version>` | Which plugin, same idea as a dependency |
| `<configuration>` | Settings for the plugin |
| `<executions>` | When to run it: which `<goal>` in which `<phase>` |

This one writes `Main-Class: com.telusko.App` into the JAR, which fixes the `no main manifest attribute` error from section 10. Now `java -jar` finds your class.

### One JAR with everything inside

With Gson in the project, that JAR still fails with `NoClassDefFoundError`, because Gson is not inside. The **shade plugin** builds a **fat JAR** (also called uber JAR), with your code and all libraries:

```xml
<build>
  <plugins>
    <plugin>
      <groupId>org.apache.maven.plugins</groupId>
      <artifactId>maven-shade-plugin</artifactId>
      <version>3.6.1</version>
      <executions>
        <execution>
          <phase>package</phase>
          <goals>
            <goal>shade</goal>
          </goals>
          <configuration>
            <transformers>
              <transformer implementation="org.apache.maven.plugins.shade.resource.ManifestResourceTransformer">
                <mainClass>com.telusko.App</mainClass>
              </transformer>
            </transformers>
          </configuration>
        </execution>
      </executions>
    </plugin>
  </plugins>
</build>
```

```bash
mvn clean package
java -jar target/telusko-app-1.0-SNAPSHOT.jar     # {"id":1,"name":"Navin"}
```

Read it as: "in the `package` phase, also run the goal `shade`". The JAR grew from 3 KB to 310 KB, because Gson is now inside.

### Plugins to know

| Plugin | Work |
|---|---|
| `maven-compiler-plugin` | Compiles |
| `maven-surefire-plugin` | Runs unit tests |
| `maven-jar-plugin`, `maven-war-plugin` | Build the JAR, the WAR |
| `maven-shade-plugin` | Builds a fat JAR |
| `exec-maven-plugin` | Runs your `main` with `mvn exec:java` |
| `spring-boot-maven-plugin` | Runs and packages Spring Boot apps. The lecturer's Spring Boot projects all have it |

## 17. Effective POM

Your `pom.xml` is short, but Maven works with a much longer one:

```text
super POM  +  parent POM (if any)  +  your pom.xml  =  effective POM
```

```bash
mvn help:effective-pom
mvn help:effective-pom -Doutput=effective.xml     # save it in a file
```

In PowerShell: `mvn help:effective-pom "-Doutput=effective.xml"`.

For `telusko-app`, a 27-line `pom.xml` becomes about 250 lines. These values came from Maven, not from you:

| In the effective POM | Meaning |
|---|---|
| `<sourceDirectory>...\src\main\java` | Why your code must be there |
| `<testSourceDirectory>...\src\test\java` | Same for tests |
| `<directory>...\target` | Where output goes |
| `<finalName>telusko-app-1.0-SNAPSHOT` | Name of the JAR |
| `https://repo.maven.apache.org/maven2` | Maven Central, the default repository |
| `maven-compiler-plugin`, `maven-jar-plugin`, ... | The default plugins and their versions |

**When to use it:** a setting does not seem to work, or you want to know which version or plugin is really used.

### Where the super POM is written

It is a real file you can open, like Java's own source code. It is `org/apache/maven/model/pom-4.0.0.xml`, inside `lib/maven-model-builder-3.10.3.jar` in your Maven folder. A JAR is a ZIP, so any ZIP program opens it.

## 18. Properties, Parent and Managed Versions

These appear in nearly every Spring project of the lecturer.

### Properties

A property is a variable. Write the version once, use it many times:

```xml
<properties>
  <java.version>21</java.version>
  <spring-ai.version>1.0.0-M6</spring-ai.version>
</properties>
...
<version>${spring-ai.version}</version>
```

Plain Maven projects use `maven.compiler.release` (or `maven.compiler.source` and `maven.compiler.target`, as in the Hibernate repo). `java.version` is understood **only** with the Spring Boot parent.

### Parent

`<parent>` is inheritance for POMs, like `extends` in Java:

```xml
<parent>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-parent</artifactId>
  <version>3.4.3</version>
  <relativePath/>
</parent>
```

Your project gets the parent's settings and library versions. That is why Spring Boot dependencies have **no** `<version>`. The empty `<relativePath/>` means "take the parent from the repository, not from a folder nearby".

### dependencyManagement and BOM

`<dependencyManagement>` sets versions but **does not add** any library. A **BOM** (Bill of Materials) is a ready list of versions that work together:

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.springframework.ai</groupId>
      <artifactId>spring-ai-bom</artifactId>
      <version>${spring-ai.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>
```

The libraries themselves still go in `<dependencies>`, now without a version.

### optional

`<optional>true</optional>` means "I use it, but projects that depend on me should not get it". The lecturer's projects have it on Lombok and DevTools.

## 19. How the Lecturer's Repos Use Maven

All seven repos linked in the video were checked, plus the lecturer's Java features repo. The Core Java repo (`Javacode`) has no `pom.xml`, because those programs were compiled by hand.

| Repo | What its `pom.xml` shows |
|---|---|
| [hibernateyt](https://github.com/navinreddy20/hibernateyt) | Plain Maven: properties and two dependencies (PostgreSQL, Hibernate) |
| [spring6yt](https://github.com/navinreddy20/spring6yt) Parts 8–11 | Quickstart project + `spring-context`, without Spring Boot |
| [spring6yt](https://github.com/navinreddy20/spring6yt), other parts | Spring Boot parent, starters, `spring-boot-maven-plugin` |
| [MicroserviceTutorials](https://github.com/navinreddy20/MicroserviceTutorials) | Four separate Maven projects, each with the Spring Cloud BOM |
| [SpringAIwithModels](https://github.com/navinreddy20/SpringAIwithModels) | The Spring AI BOM and a version property |
| [kafka-telusko](https://github.com/telusko-aliens/kafka-telusko) | Two separate Spring Boot projects, `producer` and `consumer`, each with its own wrapper |
| [JavaNewFeatures](https://github.com/navinreddy20/JavaNewFeatures) | Only properties, no dependencies |

Scopes you will see there:

| Dependency | Scope | Why |
|---|---|---|
| `spring-boot-starter-test` | `test` | Only tests use it |
| `h2`, `postgresql` | `runtime` | Your code uses JDBC or JPA types, the driver is only needed while running |
| `lombok` | none, but `optional` | Needed while compiling |

### Run one of these projects

```bash
git clone https://github.com/navinreddy20/hibernateyt.git
cd hibernateyt/Hibernate_Demo_01
mvn compile
mvn dependency:tree
```

This works with your setup. Two dependencies bring in many more, such as `byte-buddy` and `jakarta.persistence-api`. Running the program also needs a PostgreSQL database.

Spring Parts 8–11 still have JUnit 3.8.1 from the old template, so `mvn test` fails there as in section 10. The fix is the same.

## 20. Spring Initializr

[start.spring.io](https://start.spring.io) is a website that creates a Spring Boot project. It is an archetype with a web page instead of a command.

| Field | Choose | Same as |
|---|---|---|
| Project | Maven | The build tool |
| Language | Java | |
| Spring Boot | The default, not `SNAPSHOT` | Version of the parent |
| Group | `com.telusko` | `groupId` |
| Artifact | `demo` | `artifactId` |
| Packaging | Jar | `<packaging>` |
| Java | Your version or lower | `<java.version>` |
| Dependencies | Spring Web | `<dependencies>` |

Check the **Project** field, because Gradle can be selected by default.

Click **Generate**, extract the ZIP and open the folder in VS Code. VS Code can also do it: install the **Spring Boot Extension Pack**, press `Ctrl + Shift + P` and choose **Spring Initializr: Create a Maven Project**.

```text
demo/
├── .mvn/wrapper/maven-wrapper.properties
├── mvnw, mvnw.cmd                     <- Maven wrapper (section 21)
├── pom.xml
├── HELP.md
└── src/
    ├── main/java/com/telusko/demo/DemoApplication.java
    ├── main/resources/application.properties
    └── test/java/com/telusko/demo/DemoApplicationTests.java
```

### Build and run

```bash
mvn spring-boot:run                          # run while developing, Ctrl + C to stop
mvn clean package
java -jar target/demo-0.0.1-SNAPSHOT.jar     # run the built JAR
```

Open <http://localhost:8080>. A **404 error page is correct** here: the server is running, but you have not written a page yet.

`java -jar` works without extra settings, because the Spring Boot plugin adds one more goal after `jar`:

```text
[INFO] --- jar:3.5.1:jar (default-jar) @ demo ---
[INFO] --- spring-boot:4.2.0:repackage (repackage) @ demo ---
```

| File in `target` | Size | Contains |
|---|---|---|
| `demo-0.0.1-SNAPSHOT.jar.original` | 3 KB | Only your classes |
| `demo-0.0.1-SNAPSHOT.jar` | 20 MB | Your classes, all libraries and the Tomcat server |

**Newer names:** Spring Boot 4 uses `spring-boot-starter-webmvc`, the lecturer's Spring Boot 3 projects use `spring-boot-starter-web`.

## 21. Maven Wrapper

`mvnw` (Linux) and `mvnw.cmd` (Windows) are small scripts inside a project. They download the **exact Maven version** the project wants, so nobody needs to install Maven.

| Linux | Command Prompt | PowerShell |
|---|---|---|
| `./mvnw clean package` | `mvnw.cmd clean package` | `.\mvnw clean package` |

The version is written in `.mvn/wrapper/maven-wrapper.properties`. On Linux, `Permission denied` is fixed with `chmod +x mvnw`. To add the wrapper to your own project, run `mvn wrapper:wrapper`. Commit these files to Git.

## 22. Multi-Module Project

Large applications are split into parts, with one parent:

```text
shop/
├── pom.xml          <packaging>pom</packaging>, lists the modules
├── core/pom.xml     shared code
└── app/pom.xml      depends on core
```

```xml
<!-- shop/pom.xml -->
<packaging>pom</packaging>
<modules>
  <module>app</module>
  <module>core</module>
</modules>
```

Run `mvn clean package` in `shop`. Maven builds all modules and works out the order itself: `core` first, although `app` is listed first, because `app` needs `core`.

The lecturer's microservices are **not** like this. They are four independent projects, so each one can be built and deployed alone.

## 23. settings.xml and Nexus

`pom.xml` belongs to the **project**. `settings.xml` belongs to **your computer** and is not in the project.

| File | For |
|---|---|
| `.m2/settings.xml` in your home folder | You. It does not exist until you create it |
| `conf/settings.xml` in the Maven folder | Everyone on the computer. It has examples in comments |

**Nexus** is the company's own repository server. It keeps the company's private JARs and can also hold copies of libraries from Central.

**To download through Nexus,** add a mirror in `settings.xml`:

```xml
<settings>
  <mirrors>
    <mirror>
      <id>company-nexus</id>
      <mirrorOf>*</mirrorOf>
      <url>https://nexus.example.com/repository/maven-public/</url>
    </mirror>
  </mirrors>
</settings>
```

**To upload with `mvn deploy`,** say where in `pom.xml`:

```xml
<distributionManagement>
  <snapshotRepository>
    <id>company-snapshots</id>
    <url>https://nexus.example.com/repository/maven-snapshots/</url>
  </snapshotRepository>
</distributionManagement>
```

Without this, `mvn deploy` fails with `repository element was not specified in the POM inside distributionManagement`. Use `<repository>` in the same place for release versions.

**Never put passwords in `pom.xml`**, because it goes to Git. They go in `<servers>` in `settings.xml`, with the same `<id>`.

## 24. Solving Maven Problems

Find the **first** `[ERROR]` line. The lines after it are usually only results of it.

| Problem | Try |
|---|---|
| `mvn` is not recognized | Check `Path`, reopen VS Code |
| `no POM in this directory` | `cd` into the project, or quote `-D` in PowerShell |
| `release version 25 not supported` | `mvn -v`: the JDK is older than your setting |
| Dependency cannot be resolved | Check the three coordinates and the internet, then use `-U` |
| `NoClassDefFoundError` when running the JAR | The library is not inside: fat JAR or `exec:java` |
| VS Code shows red lines but `mvn compile` passes | `Ctrl + Shift + P` → **Java: Clean Java Language Server Workspace** |
| Setting seems ignored | `mvn help:effective-pom` |
| Need more details | `mvn -e` (full error) or `mvn -X` (everything) |

### Your usual order of work

1. Create the project: archetype or Spring Initializr.
2. Set the Java version in `pom.xml`.
3. Find a library in the browser, paste it into `<dependencies>`.
4. Write code in `src/main/java` and tests in `src/test/java`.
5. `mvn test` while working.
6. `mvn clean package` to build.
7. Run the JAR, or put the WAR on a server.

## Quick Revision

| Term | One line |
|---|---|
| Maven | Build tool: builds, fixes the project structure, downloads libraries |
| JAR / WAR | Package for a normal app / for a web app on a server |
| `pom.xml` | File where you tell Maven what you need |
| Archetype | Project template |
| Group ID / Artifact ID / Version | Owner / name / release: together they identify an artifact |
| SNAPSHOT | Version still in development |
| Packaging | What gets built: `jar`, `war` or `pom` |
| `src/main/java`, `src/test/java` | Your code, test code |
| `target` | Generated files, safe to delete |
| `mvn compile` | Makes `.class` files |
| `mvn test` | Compiles and runs the tests |
| `mvn package` | Compiles, tests, builds the JAR or WAR |
| `mvn install` | Also copies it to the local repository |
| `mvn clean` | Deletes `target` |
| Phase / goal | Step of the build / work done by a plugin |
| Local / central / remote | `.m2` on your computer / public / company server |
| Dependency | Library your project needs |
| Transitive dependency | Library needed by your library |
| Scope | When a dependency is needed |
| `-Dname=value` | Gives Maven a property; quote it in PowerShell |
| Three lifecycles | `default` (build), `clean` (delete `target`), `site` (documentation) |
| `mvnrepository.com` | Website to search for dependencies and copy the XML |
| Plugin | Does Maven's work; set it up in `<build>` |
| Fat JAR | Your code and all its libraries in one JAR |
| Effective POM | Super POM + parent + your `pom.xml` |
| `<parent>` | Inherits settings and versions from another POM |
| `<dependencyManagement>` / BOM | Sets versions without adding libraries / ready list of versions |
| Spring Initializr | Website that creates a Spring Boot project |
| `mvnw` | Wrapper script: runs the project's own Maven version |
| Multi-module | One parent POM that builds several projects |
| `settings.xml` | Maven settings of your computer |
| Nexus | Company repository server |

## Check Yourself

1. What three things does Maven do for you?
2. What is the difference between a JAR and a WAR?
3. Why is the order compile, test, package and not compile, package, test?
4. In `archetype:generate`, which word is the plugin and which is the goal?
5. Does `-DarchetypeVersion=1.0` set your project's version?
6. Why does the lecturer's command fail in PowerShell without quotes?
7. Which three values identify an artifact?
8. Where do application code, test code and generated files go?
9. You run `mvn package`. Do you need `mvn compile` first?
10. Why do people write `mvn clean package`?
11. What is the difference between `mvn package` and `mvn install`?
12. In what order does Maven look for a library?
13. Why does JUnit have the scope `test`?
14. You added only JUnit. Why is `hamcrest-core` downloaded?
15. `mvn test` says JUnit 3.8.1 is not supported. What do you change?
16. Which command shows the dependency tree?
17. Which `pom.xml` tag makes the web project build a WAR?
18. How do you save and quit in `vi`?
19. Name the three Maven lifecycles.
20. Does your app take a library directly from Maven Central?
21. What is the difference between a dependency and a plugin?
22. `java -jar` says `no main manifest attribute`. What is missing?
23. What is the effective POM made of?
24. Why do Spring Boot dependencies have no `<version>`?
25. Does `<dependencyManagement>` add a library to your project?
26. Why does a new Spring Boot web project show a 404 page?
27. Why is the Spring Boot JAR about 20 MB?
28. What does `mvnw` give you that `mvn` does not?
29. Where do you write the password for Nexus?

<details>
<summary>Answers</summary>

1. Automates the build, gives a standard project structure, and manages dependencies.
2. A JAR holds a normal app or library and runs on the JVM. A WAR holds a web app and runs on a server such as Tomcat.
3. So that code with failing tests is never packaged.
4. `archetype` is the plugin, `generate` is the goal.
5. No. It is the version of the template. Your project gets `1.0-SNAPSHOT` by default.
6. PowerShell splits `-DarchetypeVersion=1.0` at the dot, so Maven receives `.0` as a separate word.
7. Group ID, artifact ID and version.
8. `src/main/java`, `src/test/java` and `target`.
9. No. A phase runs all the phases before it.
10. `package` does not delete old files, because `clean` is in another lifecycle.
11. `install` also copies the artifact to your local repository, so your other projects can use it.
12. Local repository first, then Central or another remote repository. The download is saved in local.
13. Only the tests need it, so it stays out of the main code and the WAR.
14. It is a transitive dependency: JUnit 4 needs it.
15. Change the JUnit version in `pom.xml` to `4.13.2`.
16. `mvn dependency:tree`.
17. `<packaging>war</packaging>`.
18. Press `Esc`, type `:wq`, press Enter.
19. `default`, `clean` and `site`.
20. No. Maven saves it in the local repository first, and your app uses it from there.
21. Your code uses a dependency. Maven uses a plugin to do the build.
22. The `Main-Class` line. Set `<mainClass>` in the JAR plugin.
23. The super POM, the parent POM if there is one, and your `pom.xml`.
24. The Spring Boot parent already sets the versions.
25. No, it only sets versions. The library must also be in `<dependencies>`.
26. The server works, but you have not written any page yet.
27. It contains all the libraries and the Tomcat server.
28. The exact Maven version of the project, without installing Maven.
29. In `<servers>` in `settings.xml`, never in `pom.xml`.

</details>
