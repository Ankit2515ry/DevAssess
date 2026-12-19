# Docker for Java Developers

- **Video:** [starts at 47:18:23](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=170303s)
- **Lecturer's code:** none of the lecturer's repos (`spring6yt`, `spring6-course`, `SpringMongoDB`, …) has a Dockerfile or Compose file, so the examples here are my own: a small Spring Boot **`rest-demo`** app (Student REST API + PostgreSQL), containerized step by step the way the lecture goes — run Java in a container → put a Spring Boot jar in an image → Dockerfile → app + database with Docker Compose.
- **What was really run here, and what wasn't:** this machine has **no Docker installed** (no Docker Desktop, no WSL2), so `docker ...` commands were **not** executed. Their outputs are described from Docker's documented behaviour and marked *(expected)*. Everything that doesn't need a Docker daemon **was** run for real, and those outputs are marked *(real)*:
  - building an actual OCI image with **Jib** (no daemon needed) and opening it up,
  - Spring Boot's **layered jar** tools,
  - real image sizes from the **Docker Hub API**,
  - the app with **environment-variable config** (what `docker run -e` and Compose do) against PostgreSQL, and the error when the database can't be reached,
  - JVM memory defaults relevant to containers.

---

## 1. The problem Docker solves

"**It works on my machine.**" Your Spring Boot app needs: the right JDK version, the right OS libraries, environment variables, a PostgreSQL of the right version, config files. The tester, the server, and your teammate all have slightly different setups, so the app breaks somewhere else.

Docker packages **the app + everything it needs to run** (JRE, OS libraries, config) into one **image**. That image runs the same way on any machine with Docker: your laptop, a test server, AWS, Kubernetes.

Other wins:
- New developer: `docker compose up` instead of a day of installing PostgreSQL, Kafka, Redis…
- Try any version of anything without installing it (`docker run postgres:17`, `docker run eclipse-temurin:25-jdk jshell`).
- Run many isolated apps on one server.
- It's the unit that cloud platforms and Kubernetes deploy (next parts: cloud deployment, microservices).

---

## 2. Virtual machines vs containers

```
      Virtual machines                         Containers
┌─────────┐ ┌─────────┐ ┌─────────┐   ┌─────────┐ ┌─────────┐ ┌─────────┐
│  App A  │ │  App B  │ │  App C  │   │  App A  │ │  App B  │ │  App C  │
│ JRE+libs│ │ JRE+libs│ │ Py+libs │   │ JRE+libs│ │ JRE+libs│ │ Py+libs │
│Guest OS │ │Guest OS │ │Guest OS │   └─────────┘ └─────────┘ └─────────┘
└─────────┘ └─────────┘ └─────────┘   ┌───────────────────────────────────┐
┌───────────────────────────────────┐ │   Container engine (Docker)       │
│   Hypervisor (VirtualBox, Hyper-V)│ ├───────────────────────────────────┤
├───────────────────────────────────┤ │   Host OS kernel (Linux)          │
│   Host OS / hardware              │ ├───────────────────────────────────┤
└───────────────────────────────────┘ │   Hardware                        │
                                      └───────────────────────────────────┘
```

| | Virtual machine | Container |
|---|---|---|
| Contains | A full guest OS with its own kernel | Only the app + its libraries; **shares the host's kernel** |
| Size | GBs | MBs (alpine base: 3.9 MB) |
| Start time | Minutes | Seconds (or less) |
| Isolation | Strong (separate kernel) | Process-level (Linux **namespaces** + **cgroups**) |
| Runs a different OS kernel? | Yes (Windows VM on Linux) | No — Linux containers need a Linux kernel |

How a container is isolated (Linux kernel features, not Docker inventions):
- **Namespaces** — the process sees its own process list (it's PID 1), network, hostname, filesystem.
- **cgroups** — limit CPU and memory.
- **Union filesystem** (overlayfs) — stacks read-only image layers + one writable layer.

On Windows and macOS, Docker Desktop runs a small **Linux VM** (WSL2 on Windows) and the containers run inside it.

C++ comparison: a VM is like emulating a whole computer; a container is like running your program in a `chroot` jail with resource limits — the same kernel, but it can only see its own files and processes.

---

## 3. Docker's architecture and vocabulary

```
 docker CLI  ──REST API──►  dockerd (Docker daemon) ──► containerd ──► runc ──► container process
  (client)                       │
                                 └── pull / push ──► Registry (Docker Hub, GHCR, ECR, ...)
```

| Term | Meaning | Java analogy |
|---|---|---|
| **Image** | Read-only template: filesystem layers + config (entrypoint, env, ports) | A **class** / a `.jar` |
| **Container** | A running (or stopped) instance of an image, with its own writable layer | An **object** / a running JVM |
| **Dockerfile** | Text recipe to build an image | Source code / `pom.xml` |
| **Layer** | One filesystem change (one Dockerfile step), cached and shared between images | Maven's local repo caching jars |
| **Registry** | Server that stores images | **Maven Central** |
| **Repository** | Versions of one image in a registry (`eclipse-temurin`) | An artifact (`groupId:artifactId`) |
| **Tag** | Version label (`21-jre`, `latest`) | A version (`3.3.2`) |
| **Digest** | Content hash `sha256:…` — the exact immutable image | A checksum |
| **Volume** | Storage that survives container removal | — |
| **Network** | Virtual network so containers can talk | — |

Image name format: `[registry/][namespace/]repository[:tag|@digest]`
- `postgres:17` = `docker.io/library/postgres:17` (official images live under `library`)
- `telusko/rest-demo:1.0` = your own image on Docker Hub
- `ghcr.io/user/app:1.0` = GitHub Container Registry

**OCI** (Open Container Initiative, 2015) standardizes the image format and runtime, so images built by Docker, Jib, Buildpacks or Podman all run anywhere.

`latest` is just a tag name — it doesn't mean "newest" and can be stale. Real example: Docker Hub's `openjdk` repository has **no `latest` tag at all** (the API returned nothing for it).

---

## 4. Installing Docker

| OS | Install |
|---|---|
| **Windows 10/11** | **Docker Desktop** (https://docs.docker.com/desktop/setup/install/windows-install/). Needs **WSL2** (`wsl --install` in an admin terminal, then reboot) and virtualization enabled in BIOS. |
| macOS | Docker Desktop (Apple silicon or Intel build) |
| Linux | **Docker Engine**: https://docs.docker.com/engine/install/ (e.g. Ubuntu: add Docker's apt repo, `apt install docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin`). Then `sudo usermod -aG docker $USER` to use it without `sudo`. |

Docker Desktop is free for personal use, education and small companies; larger companies need a paid plan. Alternatives: Podman, Rancher Desktop, Colima (macOS).

Check the install:

```bash
docker version            # client AND server (daemon) versions; "Cannot connect to the Docker daemon" = engine not running
docker info
docker run hello-world
```

`hello-world` *(expected)*:

```
Unable to find image 'hello-world:latest' locally
latest: Pulling from library/hello-world
...
Hello from Docker!
This message shows that your installation appears to be working correctly.

To generate this message, Docker took the following steps:
 1. The Docker client contacted the Docker daemon.
 2. The Docker daemon pulled the "hello-world" image from the Docker Hub.
 3. The Docker daemon created a new container from that image which runs the
    executable that produces the output you are currently reading.
 4. The Docker daemon streamed that output to the Docker client, which sent it
    to your terminal.
```

Those 4 steps are the whole architecture from section 3. (The image is only a few KB — Docker Hub reported ≈0.0 MB compressed.)

On this machine: `docker` and `wsl` were not found ("The Windows Subsystem for Linux is not installed").

---

## 5. Images and containers: the basic commands

```bash
docker pull eclipse-temurin:21-jdk         # download an image (docker run does this automatically if missing)
docker images                              # list local images (also: docker image ls)
docker run hello-world                     # create + start a container
docker ps                                  # running containers
docker ps -a                               # all containers, including stopped ones
```

`docker run` options you'll use all the time:

| Option | Meaning |
|---|---|
| `-it` | interactive + terminal (for shells, jshell) |
| `-d` | detached: run in the background, print the container id |
| `--name app` | give it a name (otherwise a random one like `quirky_turing`) |
| `--rm` | delete the container when it stops |
| `-p 8081:8080` | publish a port: **host 8081 → container 8080** |
| `-e KEY=value` | environment variable |
| `--env-file .env` | many env variables from a file |
| `-v name:/path` / `-v /host/dir:/path` | volume / bind mount |
| `--network net` | attach to a network |
| `-m 512m`, `--cpus 1` | memory / CPU limit |
| `--restart unless-stopped` | auto-restart policy |

Managing containers:

```bash
docker stop app            # SIGTERM, then SIGKILL after 10 s
docker start app           # start a stopped container again (same writable layer)
docker restart app
docker logs app            # stdout/stderr of the container; -f to follow, --tail 50
docker exec -it app bash   # open a shell INSIDE a running container (sh on alpine)
docker inspect app         # full JSON: IP, mounts, env, ...
docker stats               # live CPU/memory per container
docker cp app:/app/x.log . # copy files in/out
docker rm app              # delete a stopped container (-f to force a running one)
docker rmi telusko/rest-demo:1.0     # delete an image
docker system prune        # delete stopped containers, unused networks, dangling images
docker system df           # disk usage
```

**Image vs container lifecycle:**

```
 Dockerfile ──docker build──► Image ──docker run──► Container (running) ──stop──► Container (exited) ──rm──► gone
                                ▲                                                  │
                                └────────────── docker commit (rare) ◄─────────────┘
```

Each `docker run` creates a **new** container. Changes made inside a container (files written, packages installed) are lost when the container is removed — unless they're in a **volume**.

---

## 6. Choosing a Java base image

The old official **`openjdk`** image is **deprecated** (since July 2022). Real Docker Hub data: its description is now "Pre-release / non-production builds of OpenJDK", and `openjdk:22-jdk` was last pushed on **2024-03-16** — no security updates since. Many old tutorials use `FROM openjdk:17` — don't.

Use a maintained distribution instead:

| Image | From | Notes |
|---|---|---|
| **`eclipse-temurin`** | Eclipse Adoptium | The most common choice; Ubuntu-based, `-alpine` variants |
| `amazoncorretto` | Amazon | Amazon Linux based |
| `bellsoft/liberica-runtime-container` | BellSoft | Used by Spring Boot's Buildpacks |
| `mcr.microsoft.com/openjdk/jdk` | Microsoft | |
| `gcr.io/distroless/java21-debian12` | Google | No shell, no package manager: tiny attack surface, hard to debug |

**JDK vs JRE vs alpine** — real compressed sizes from the Docker Hub API (linux/amd64, December 2026):

| Image | Compressed size |
|---|---|
| `eclipse-temurin:21-jdk` | 224.7 MB |
| `eclipse-temurin:21-jre` | 115.5 MB |
| `eclipse-temurin:21-jre-alpine` | 76.7 MB |
| `eclipse-temurin:25-jdk` | **151.0 MB** |
| `eclipse-temurin:25-jre` | 117.4 MB |
| `eclipse-temurin:25-jre-alpine` | 78.0 MB |
| `openjdk:22-jdk` (deprecated) | 289.5 MB |
| `amazoncorretto:21` | 225.4 MB |
| `postgres:17` / `postgres:17-alpine` | 176.6 / 120.1 MB |
| `ubuntu:24.04` | 29.8 MB |
| `alpine:latest` | 3.9 MB |

- **JDK** has the compiler (`javac`), `jshell`, `jlink`… → use it to **build**.
- **JRE** only runs code → use it to **run**. About half the size: less to download, fewer things to attack.
- **alpine** uses musl libc instead of glibc. Smaller, but occasionally native libraries (e.g. some JNI-based drivers) behave differently.
- Why is the JDK 25 image smaller than JDK 21's? Most likely JEP 493 (JDK 24): JDK builds can now leave out the `jmods` directory because `jlink` no longer needs it.

Pick the image's Java version = the version you compile for (`<java.version>21</java.version>` → `21-jre`). Running Java 21 bytecode on an 17 image gives `UnsupportedClassVersionError: ... class file version 65.0, this version of the Java Runtime only recognizes class file versions up to 61.0`.

---

## 7. Running Java without installing Java

```bash
docker run -it --rm eclipse-temurin:25-jdk jshell
```

*(expected)*: the image is pulled, then `|  Welcome to JShell -- Version 25...` and the `jshell>` prompt. `/exit` quits, and `--rm` deletes the container.

```bash
docker run --rm eclipse-temurin:21-jdk java -version     # anything after the image name replaces the default command
docker run -it --rm eclipse-temurin:21-jdk bash          # look around: ls /opt/java/openjdk, cat /etc/os-release
```

**Run your own `Hello.java`** by mounting the current folder into the container (`-v`) and setting the working directory (`-w`):

```java
public class Hello {
    public static void main(String[] args) {
        System.out.println("Hello from " + System.getProperty("os.name") + ", Java " + System.getProperty("java.version"));
    }
}
```

```bash
docker run --rm -v "$PWD":/src -w /src eclipse-temurin:21-jdk java Hello.java      # Linux/macOS/Git Bash
```
```bat
docker run --rm -v "%cd%":/src -w /src eclipse-temurin:21-jdk java Hello.java
```
```powershell
docker run --rm -v "${PWD}:/src" -w /src eclipse-temurin:21-jdk java Hello.java
```

*(expected)* `Hello from Linux, Java 21.0.x` — even on Windows, because the container is Linux. (`java Hello.java` runs a single source file directly — since Java 11, JEP 330.)

---

## 8. The Spring Boot app we containerize

`rest-demo` (Spring Boot 3.3.2, Java 21): Web + Data JPA + PostgreSQL + Actuator.

```java
@Entity
public class Student {
    @Id
    private int rollNo;
    private String name;
    private int marks;
    // constructors, getters, setters
}

public interface StudentRepo extends JpaRepository<Student, Integer> { }

@RestController
public class StudentController {
    private final StudentRepo repo;
    public StudentController(StudentRepo repo) { this.repo = repo; }

    @GetMapping("/")                       // shows WHERE the app runs: handy to prove it's in a container
    public Map<String, Object> info() throws Exception {
        return Map.of(
                "host", InetAddress.getLocalHost().getHostName(),
                "java", System.getProperty("java.version"),
                "os", System.getProperty("os.name"),
                "cpus", Runtime.getRuntime().availableProcessors(),
                "maxHeapMB", Runtime.getRuntime().maxMemory() / 1024 / 1024);
    }

    @GetMapping("/students")
    public List<Student> all() { return repo.findAll(); }

    @PostMapping("/students")
    public Student add(@RequestBody Student s) { return repo.save(s); }
}
```

`application.properties`:

```properties
spring.application.name=rest-demo
spring.datasource.url=jdbc:postgresql://localhost:5432/students
spring.datasource.username=postgres
spring.datasource.password=0000
spring.jpa.hibernate.ddl-auto=update
management.endpoints.web.exposure.include=health,info
```

`pom.xml`: `<finalName>rest-demo</finalName>` in `<build>` gives the fixed jar name `target/rest-demo.jar` (easier in a Dockerfile than `rest-demo-0.0.1-SNAPSHOT.jar`).

Build: `mvn clean package -DskipTests` → *(real)* `target/rest-demo.jar`, 49,003,843 bytes. (Its date shows 1980 because Spring Boot's parent sets `project.build.outputTimestamp` for reproducible builds.)

Run outside Docker *(real)*, with config from **environment variables** (exactly what Docker will do):

```bash
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5499/students SERVER_PORT=8091 java -jar target/rest-demo.jar
```

```
Tomcat started on port 8091 (http) with context path '/'
Started RestDemoApplication in 10.266 seconds
POST /students {"rollNo":1,"name":"Navin","marks":90}  -> {"rollNo":1,"name":"Navin","marks":90}
GET  /students          -> [{"rollNo":1,"name":"Navin","marks":90}]
GET  /                  -> {"cpus":16,"host":"ANKIT","os":"Windows 11","java":"25.0.5.1","maxHeapMB":3944}
GET  /actuator/health   -> {"status":"UP"}
```

**Relaxed binding**: Spring Boot maps env var `SPRING_DATASOURCE_URL` → property `spring.datasource.url` (uppercase, `.` → `_`, remove `-`). Env vars **override** `application.properties`. That's how one image runs with different databases in dev/test/prod.

---

## 9. Way 1 (manual): copy the jar into a container and `commit`

This shows what an image *is* before learning Dockerfiles. Not used in real projects.

```bash
docker run -dit --name temp eclipse-temurin:21-jre          # a running container with Java
docker cp target/rest-demo.jar temp:/tmp/rest-demo.jar      # copy the jar into it
docker commit --change='CMD ["java","-jar","/tmp/rest-demo.jar"]' temp telusko/rest-demo:v1   # save as a new image
docker rm -f temp
docker images                                                # telusko/rest-demo  v1  ...
docker run -p 8081:8080 telusko/rest-demo:v1
```

Problems: not repeatable, nobody knows how the image was made, no caching. → Use a **Dockerfile**.

---

## 10. Way 2: the Dockerfile

`Dockerfile` (no extension) in the project root:

```dockerfile
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/rest-demo.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

Build and run:

```bash
mvn clean package -DskipTests
docker build -t telusko/rest-demo:1.0 .          # "." = build context (the folder sent to the daemon)
docker images
docker run -d --name rest-demo -p 8081:8080 telusko/rest-demo:1.0
docker logs -f rest-demo
```

### Dockerfile instructions

| Instruction | Does | Example |
|---|---|---|
| `FROM` | base image (first line; can appear several times = multi-stage) | `FROM eclipse-temurin:21-jre` |
| `WORKDIR` | set (and create) the working directory | `WORKDIR /app` |
| `COPY` | copy files from the build context into the image | `COPY target/*.jar app.jar` |
| `ADD` | like COPY, but also downloads URLs and unpacks local tar files — prefer `COPY` | |
| `RUN` | run a command **at build time** (new layer) | `RUN apt-get update && apt-get install -y curl` |
| `ENV` | environment variable (build time and run time) | `ENV SPRING_PROFILES_ACTIVE=prod` |
| `ARG` | build-time variable (`docker build --build-arg`) | `ARG JAR_FILE=target/*.jar` |
| `EXPOSE` | **documents** the port; does NOT publish it (`-p` does) | `EXPOSE 8080` |
| `USER` | run as this user (not root) | `USER spring` |
| `ENTRYPOINT` | the executable that always runs | `ENTRYPOINT ["java","-jar","app.jar"]` |
| `CMD` | default arguments (or default command); replaced by args after `docker run image ...` | `CMD ["--server.port=8080"]` |
| `HEALTHCHECK` | command Docker runs to check health | `HEALTHCHECK CMD curl -f http://localhost:8080/actuator/health \|\| exit 1` |
| `LABEL` | metadata | `LABEL org.opencontainers.image.source=...` |

**`ENTRYPOINT` vs `CMD`:** with `ENTRYPOINT ["java","-jar","app.jar"]`, then `docker run img --server.port=9090` **appends** `--server.port=9090`. With only `CMD [...]`, `docker run img bash` **replaces** the whole command.

**Exec form vs shell form:** `ENTRYPOINT ["java","-jar","app.jar"]` (JSON array) runs `java` directly as **PID 1**, so `docker stop`'s SIGTERM reaches the JVM and Spring shuts down gracefully. Shell form `ENTRYPOINT java -jar app.jar` runs `/bin/sh -c ...`; the shell gets the signal, and Java is killed after the 10 s timeout. Always use the exec form.

### Port mapping

```
 browser → localhost:8081 (host) ──-p 8081:8080──► container:8080 → Tomcat
```

`-p 8081:8080` means **host:container**. The app inside still listens on 8080. Error if 8081 is already used on the host: `Bind for 0.0.0.0:8081 failed: port is already allocated`. Use `-p 127.0.0.1:8081:8080` to allow only local access.

### `.dockerignore`

Files not sent to the build context (faster builds, no secrets in images):

```
.git
.idea
*.iml
node_modules
target/*
!target/rest-demo.jar
.env
```

---

## 11. Layers and caching (why order matters)

Each `RUN`/`COPY`/`ADD` creates a **layer**. When you rebuild, Docker reuses cached layers **until the first step whose input changed**; everything after it is rebuilt.

The simple Dockerfile above copies one 49 MB jar. Change one line of Java → the whole 49 MB layer is new → push/pull 49 MB again, even though only ~30 KB of your classes changed. A real look inside the jar:

```bash
java -Djarmode=tools -jar target/rest-demo.jar list-layers      # Spring Boot 3.3+
```

*(real)*:

```
dependencies
spring-boot-loader
snapshot-dependencies
application
```

```bash
java -Djarmode=tools -jar target/rest-demo.jar extract --layers --launcher --destination extracted
```

*(real)* sizes after extraction:

| Layer | Size | Files | Changes when |
|---|---|---|---|
| `dependencies` | 47 MB | 63 | you change dependencies (rare) |
| `spring-boot-loader` | 616 KB | 95 | you upgrade Spring Boot (rare) |
| `snapshot-dependencies` | 0 | 0 | SNAPSHOT dependencies change |
| `application` | **30 KB** | 11 | **every code change** |

The layer list comes from `BOOT-INF/layers.idx` inside the jar *(real)*:

```
- "dependencies":
  - "BOOT-INF/lib/"
- "spring-boot-loader":
  - "org/"
- "snapshot-dependencies":
- "application":
  - "BOOT-INF/classes/"
  - "BOOT-INF/classpath.idx"
  - "BOOT-INF/layers.idx"
  - "META-INF/"
```

The older `-Djarmode=layertools` still works but prints *(real)* `Warning: This command is deprecated. Use '-Djarmode=tools list-layers' instead.`

### Layered Dockerfile

```dockerfile
FROM eclipse-temurin:21-jre AS extract
WORKDIR /extract
COPY target/rest-demo.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=extract /extract/extracted/dependencies/ ./
COPY --from=extract /extract/extracted/spring-boot-loader/ ./
COPY --from=extract /extract/extracted/snapshot-dependencies/ ./
COPY --from=extract /extract/extracted/application/ ./
EXPOSE 8080
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
```

Now a code change rebuilds only the last 30 KB layer. Verified *(real)*: the four extracted folders merged into one folder start with `java org.springframework.boot.loader.launch.JarLauncher` ("Starting RestDemoApplication v0.0.1-SNAPSHOT…"). The launcher's package is `org.springframework.boot.loader.launch` since Boot 3.2 (before: `org.springframework.boot.loader.JarLauncher`).

---

## 12. Multi-stage build: compile inside Docker too

So the build machine needs only Docker (no JDK or Maven):

```dockerfile
# ---- stage 1: build with the JDK ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -q dependency:go-offline          # cached as long as pom.xml doesn't change
COPY src src
RUN ./mvnw -q package -DskipTests

# ---- stage 2: run with the JRE ----
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 spring       # don't run as root
USER spring
COPY --from=build /workspace/target/rest-demo.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

- Only the **last** stage ends up in the image: JDK, Maven, sources and `~/.m2` stay behind.
- `COPY pom.xml` → `dependency:go-offline` **before** `COPY src` means dependencies are downloaded once and cached; editing code doesn't re-download them.
- On alpine use `addgroup -S spring && adduser -S spring -G spring`.
- Windows trap: if `mvnw` was checked out with CRLF line endings, `RUN ./mvnw` fails with `/bin/sh: ./mvnw: not found` or `/usr/bin/env: 'sh\r': No such file or directory`. Fix with `git config core.autocrlf input` / a `.gitattributes` line `mvnw text eol=lf`, and `chmod +x mvnw` (or `RUN chmod +x mvnw`).

---

## 13. Way 3: images without writing a Dockerfile

### Spring Boot Buildpacks: `spring-boot:build-image`

```bash
mvn spring-boot:build-image -Dspring-boot.build-image.imageName=telusko/rest-demo:1.0
./gradlew bootBuildImage --imageName=telusko/rest-demo:1.0
```

Uses **Cloud Native Buildpacks** (Paketo): detects a Java app, picks a JRE (BellSoft Liberica), uses the layered jar, sets memory flags, runs as non-root. Needs a running Docker daemon. Since Spring Boot 2.3.

### Jib (Google): builds the image **without Docker**

`pom.xml`:

```xml
<plugin>
    <groupId>com.google.cloud.tools</groupId>
    <artifactId>jib-maven-plugin</artifactId>
    <version>3.4.4</version>
    <configuration>
        <from><image>eclipse-temurin:21-jre</image></from>
        <to><image>telusko/rest-demo:1.0</image></to>
        <container><ports><port>8080</port></ports></container>
    </configuration>
</plugin>
```

| Goal | Result | Needs Docker? |
|---|---|---|
| `mvn compile jib:build` | builds and **pushes** straight to a registry | no |
| `mvn compile jib:dockerBuild` | loads into the local Docker daemon | yes |
| `mvn compile jib:buildTar` | writes `target/jib-image.tar` | **no** |

Real run of `jib:buildTar` on this machine (no Docker installed):

```
[INFO] Containerizing application to file at '...\rest-demo\target\jib-image.tar'...
[WARNING] Base image 'eclipse-temurin:21-jre' does not use a specific image digest - build may not be reproducible
[INFO] Using base image with digest: sha256:29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b
[INFO] Container entrypoint set to [java, -cp, @/app/jib-classpath-file, com.telusko.restdemo.RestDemoApplication]
[INFO] Built image tarball at ...\target\jib-image.tar
[INFO] BUILD SUCCESS
```

A 159 MB tar. Opening it up *(real)*:

```
RepoTags     : ['telusko/rest-demo:1.0']
Entrypoint   : ['java', '-cp', '@/app/jib-classpath-file', 'com.telusko.restdemo.RestDemoApplication']
Env          : PATH=/opt/java/openjdk/bin:..., JAVA_HOME=/opt/java/openjdk, JAVA_VERSION=jdk-21.0.13.1+2, LANG=en_US.UTF-8, ...
ExposedPorts : {'8080/tcp': {}}
architecture : amd64   os: linux
```

Layers *(real)*: the base image layers (Ubuntu 26.04 ≈ 42 MB, packages ≈ 20 MB, the JRE ≈ 53 MB), then Jib's own:

| Jib layer | Size | Content |
|---|---|---|
| dependencies | 43.6 MB | `app/libs/*.jar` |
| resources | ~1 KB | `app/resources/application.properties` |
| classes | ~2 KB | `app/classes/com/...` |
| jvm arg files | ~0.5 KB | `app/jib-classpath-file`, `app/jib-main-class-file` |

Jib doesn't use the fat jar: it runs the classes directly with a classpath file, and puts code and dependencies in separate layers automatically. The tar can later be loaded with `docker load -i target/jib-image.tar`. The base's history *(real)* shows how Temurin's image itself was built (`ENV JAVA_HOME=/opt/java/openjdk`, `RUN apt-get install ...`, `ENTRYPOINT ["/__cacert_entrypoint.sh"]`) — Jib replaced that entrypoint with its own.

| | Dockerfile | Buildpacks | Jib |
|---|---|---|---|
| Write a Dockerfile | yes | no | no |
| Needs Docker daemon | yes | yes | no (for `build`/`buildTar`) |
| Layering | you do it | automatic | automatic |
| Control | full | low | medium |

---

## 14. Networking: why `localhost` breaks in a container

Inside a container, **`localhost` is the container itself**, not your computer. If the app in a container uses `jdbc:postgresql://localhost:5432/students`, it looks for PostgreSQL *inside its own container* — there is none.

What the app prints when it can't reach the database *(real — the same app pointed at a port with nothing listening)*:

```
ERROR ... LocalContainerEntityManagerFactoryBean : Failed to initialize JPA EntityManagerFactory: Unable to create requested service
      [org.hibernate.engine.jdbc.env.spi.JdbcEnvironment] due to: Unable to determine Dialect without JDBC metadata
      (please set 'jakarta.persistence.jdbc.url' for common cases or 'hibernate.dialect' when a custom Dialect implementation must be provided)
...
exit code 1
```

The message talks about a "Dialect", but the real cause is **"can't connect to the database"** (Hibernate needs a connection to detect the DB type). When you see this in Docker, check the DB host name first.

How containers reach each other:

| Target | Use |
|---|---|
| Another container on the same **user-defined network** | its **container/service name** as host name: `jdbc:postgresql://db:5432/students` (Docker's built-in DNS) |
| A database running on your host machine | `host.docker.internal` (Docker Desktop; on Linux add `--add-host=host.docker.internal:host-gateway`) |
| The app from your browser | `localhost:<host port from -p>` |

Manually with networks:

```bash
docker network create telusko-net
docker run -d --name db --network telusko-net -e POSTGRES_PASSWORD=0000 -e POSTGRES_DB=students postgres:17
docker run -d --name app --network telusko-net -p 8081:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/students \
  -e SPRING_DATASOURCE_PASSWORD=0000 telusko/rest-demo:1.0
docker network ls
docker network inspect telusko-net
```

The default `bridge` network has **no** name-based DNS — that's why you create your own network (Compose does it automatically).

---

## 15. Volumes: keeping data

A container's writable layer is deleted with the container. Delete the PostgreSQL container → the data is gone. Keep it in a **volume**:

| Type | Syntax | Use |
|---|---|---|
| **Named volume** | `-v pgdata:/var/lib/postgresql/data` | database files; managed by Docker (`docker volume ls`, `docker volume rm`) |
| **Bind mount** | `-v "$PWD/config":/app/config` | share host files (source code, config) with a container |
| tmpfs | `--tmpfs /tmp` | in-memory scratch |

```bash
docker run -d --name db -v pgdata:/var/lib/postgresql/data -e POSTGRES_PASSWORD=0000 postgres:17
docker rm -f db                         # container gone...
docker run -d --name db -v pgdata:/var/lib/postgresql/data -e POSTGRES_PASSWORD=0000 postgres:17   # ...data back
docker volume ls
docker volume rm pgdata                 # now it's really gone
```

The PostgreSQL image's environment variables: `POSTGRES_PASSWORD` (required), `POSTGRES_USER` (default `postgres`), `POSTGRES_DB` (default = user). They only take effect when the data folder is **empty** (first start) — changing the password later in Compose won't change an existing volume's password. (`postgres:18` images changed the data path to `/var/lib/postgresql`; check the image docs when using 18.)

---

## 16. Docker Compose: app + database with one command

Running two containers, a network, a volume and many `-e` flags by hand is error-prone. **Compose** describes them in one YAML file.

`compose.yaml` (the preferred name; `docker-compose.yml` still works) — YAML validated here:

```yaml
services:
  db:
    image: postgres:17
    environment:
      POSTGRES_DB: students
      POSTGRES_USER: postgres
      POSTGRES_PASSWORD: ${DB_PASSWORD:-0000}
    volumes:
      - pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U postgres -d students"]
      interval: 5s
      timeout: 3s
      retries: 10

  app:
    build: .                               # build from ./Dockerfile
    image: telusko/rest-demo:1.0           # name of the built image
    ports:
      - "8081:8080"
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://db:5432/students    # "db" = service name
      SPRING_DATASOURCE_USERNAME: postgres
      SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD:-0000}
      JAVA_TOOL_OPTIONS: -XX:MaxRAMPercentage=75
    depends_on:
      db:
        condition: service_healthy         # wait until pg_isready succeeds
    restart: unless-stopped

volumes:
  pgdata:
```

- Compose creates one network for the file, so `app` reaches `db` by the name **`db`**.
- `${DB_PASSWORD:-0000}` is read from your shell or a `.env` file next to `compose.yaml` (keep `.env` out of Git).
- **`depends_on` alone only waits for the db container to *start*,** not for PostgreSQL to accept connections — the app would start too early and fail with the "Unable to determine Dialect" error from section 14. `condition: service_healthy` + a `healthcheck` fixes that. `restart: unless-stopped` is a second safety net.
- The top-level `version: "3.8"` line in old files is obsolete and ignored (Compose v2 warns about it).

Commands (Compose v2 is `docker compose`, a Docker plugin; the old Python `docker-compose` v1 is retired):

```bash
docker compose up -d --build     # build images, create network/volume, start everything in the background
docker compose ps
docker compose logs -f app
docker compose exec db psql -U postgres -d students -c "select * from student"
docker compose stop              # stop, keep containers
docker compose down              # remove containers + network (volume kept)
docker compose down -v           # also remove volumes = delete the data
```

*(expected)* after `up`: `db` shows `(healthy)`, then the app logs `Started RestDemoApplication`, and

```bash
curl http://localhost:8081/students
curl http://localhost:8081/          # {"host":"<container id>","os":"Linux","java":"21.0.13",...}
```

The `host` is the container's short id, and `os` is Linux — proof it runs in the container.

### Spring Boot's Docker Compose support (Boot 3.1+)

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-docker-compose</artifactId>
    <scope>runtime</scope>
    <optional>true</optional>
</dependency>
```

When you run the app from the IDE (`mvn spring-boot:run`), Boot finds `compose.yaml`, runs `docker compose up` for you, and **configures the datasource automatically** from the running `postgres` container — no URL/password in `application.properties`. It's for development only (not active in tests or in a packaged jar by default). Testcontainers (`@ServiceConnection`) does the same for tests.

---

## 17. The JVM inside a container

- **Container awareness:** since JDK 10 (backported to 8u191) the JVM reads the container's cgroup memory and CPU limits (`-XX:+UseContainerSupport`, on by default on Linux). Very old JVMs saw the host's full RAM and got killed by the kernel (**OOMKilled**, exit code 137).
- **Default heap = 25% of the memory it sees** (`MaxRAMPercentage`). Real flags on this machine:
  ```
  double MaxRAMPercentage      = 25.000000   {default}
  double InitialRAMPercentage  = 1.562500    {default}
  size_t MaxHeapSize           = 4135583744  {ergonomic}   (≈ 3944 MB = 25% of ~16 GB RAM; the app's "/" showed maxHeapMB 3944)
  ```
  With `-XX:MaxRAMPercentage=75` the same machine gave `MaxHeapSize = 12406751232` (≈ 75%).
  In a container with `-m 512m`, the default heap is only ~128 MB. For a container that runs just one JVM, set `-XX:MaxRAMPercentage=75` (leave the rest for metaspace, threads, native memory).
- `UseContainerSupport` didn't appear in `-XX:+PrintFlagsFinal` here because it's a Linux-only flag (this JVM runs on Windows).
- Pass JVM options without changing the image: `JAVA_TOOL_OPTIONS` (picked up by every JVM, it prints `Picked up JAVA_TOOL_OPTIONS: ...`), or `ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","app.jar"]`.
- CPUs: `--cpus 2` → `availableProcessors()` returns 2, which sizes GC and thread pools. Override with `-XX:ActiveProcessorCount=n`.
- **Graceful shutdown:** exec-form `ENTRYPOINT` (section 10) + `server.shutdown=graceful` (default since Boot 3.4) lets in-flight requests finish when `docker stop` sends SIGTERM.
- Exit code **137** = killed with SIGKILL (often out of memory — `docker inspect` shows `"OOMKilled": true`); **143** = stopped with SIGTERM.

---

## 18. Sharing images: Docker Hub

```bash
docker login                                         # Docker Hub username + access token
docker build -t <dockerhub-user>/rest-demo:1.0 .     # the name must start with your username
docker tag telusko/rest-demo:1.0 <dockerhub-user>/rest-demo:1.0   # or re-tag an existing image
docker push <dockerhub-user>/rest-demo:1.0
# on any other machine:
docker pull <dockerhub-user>/rest-demo:1.0
docker run -p 8081:8080 <dockerhub-user>/rest-demo:1.0
```

Errors: `denied: requested access to the resource is denied` = not logged in, or the namespace isn't yours. Other registries: GitHub (`ghcr.io`), AWS ECR, Google Artifact Registry, Azure ACR — same commands with the registry host in the name.

Building for other CPUs (an image built on an Apple-silicon Mac is arm64; cloud servers are often amd64): `docker buildx build --platform linux/amd64,linux/arm64 -t user/app:1.0 --push .`.

---

## 19. Best practices

1. Use a maintained base image (`eclipse-temurin`), **JRE** for running, pin the version (`21-jre`, or a digest `@sha256:...` for reproducible builds — Jib warned about exactly this).
2. Multi-stage builds; layered jar (or Jib/Buildpacks) for small, cache-friendly layers.
3. `COPY pom.xml` + download dependencies before `COPY src`.
4. Run as a **non-root** `USER`.
5. Exec-form `ENTRYPOINT`; one main process per container.
6. **Never bake secrets** into images (`ENV DB_PASSWORD=...` is visible with `docker inspect` / `docker history`). Pass them at run time (`-e`, `.env`, Docker/Kubernetes secrets).
7. `.dockerignore` (`.git`, `target`, `.env`).
8. Config via environment variables (Spring relaxed binding); same image in every environment.
9. Health: Actuator `/actuator/health` + Compose/Kubernetes health checks.
10. Logs to stdout (Spring Boot's default) so `docker logs` works; don't write log files inside the container.
11. Scan images: `docker scout cves <image>` (or Trivy).

---

## 20. Command cheat sheet and shell differences

| Task | Command |
|---|---|
| Version / health | `docker version`, `docker info` |
| Images | `docker pull`, `docker images`, `docker rmi`, `docker history img`, `docker image prune` |
| Build | `docker build -t name:tag .`, `docker build -f other.Dockerfile .`, `--no-cache` |
| Run | `docker run -d --name n -p 8081:8080 -e K=V img` |
| Containers | `docker ps -a`, `docker stop/start/restart/rm` |
| Inside | `docker logs -f n`, `docker exec -it n sh`, `docker cp`, `docker inspect n` |
| Resources | `docker stats`, `docker system df`, `docker system prune` |
| Networks / volumes | `docker network create/ls/inspect`, `docker volume ls/rm` |
| Compose | `docker compose up -d --build`, `ps`, `logs -f`, `exec`, `down [-v]` |
| Registry | `docker login`, `docker tag`, `docker push` |

Docker commands are the same everywhere; only shell syntax differs:

| | Linux/macOS (bash) | Command Prompt | PowerShell |
|---|---|---|---|
| Current folder in `-v` | `"$PWD":/src` | `"%cd%":/src` | `"${PWD}:/src"` |
| Line continuation | `\` | `^` | `` ` `` (backtick) |
| Env var for one command | `DB_PASSWORD=x docker compose up -d` | `set DB_PASSWORD=x` then the command | `$env:DB_PASSWORD="x"; docker compose up -d` |
| Call the API | `curl localhost:8081/students` | `curl localhost:8081/students` | `curl.exe localhost:8081/students` (or `Invoke-RestMethod`) |

Example in PowerShell:

```powershell
docker run -d --name app --network telusko-net -p 8081:8080 `
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/students `
  -e SPRING_DATASOURCE_PASSWORD=0000 telusko/rest-demo:1.0
```

Command Prompt:

```bat
docker run -d --name app --network telusko-net -p 8081:8080 ^
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/students ^
  -e SPRING_DATASOURCE_PASSWORD=0000 telusko/rest-demo:1.0
```

In Git Bash on Windows, paths like `/src` in `-v`/`-w` can be rewritten to `C:/Program Files/Git/src`; prefix the command with `MSYS_NO_PATHCONV=1` (or use `//src`).

---

## 21. Common errors

| Error | Cause | Fix |
|---|---|---|
| `docker: command not found` / `'docker' is not recognized` | Docker not installed / not on PATH | install Docker Desktop / Engine, reopen the terminal |
| `Cannot connect to the Docker daemon at unix:///var/run/docker.sock` / `error during connect: ... dockerDesktopLinuxEngine` | daemon/Docker Desktop not running | start Docker Desktop / `sudo systemctl start docker` |
| `permission denied while trying to connect to the Docker daemon socket` (Linux) | user not in `docker` group | `sudo usermod -aG docker $USER`, log out and in |
| `WSL 2 installation is incomplete` / virtualization error | Windows prerequisites | `wsl --install`, reboot, enable virtualization in BIOS |
| `Unable to find image ... pull access denied ... repository does not exist` | typo in image name/tag, or private image | check name on Docker Hub, `docker login` |
| `manifest for openjdk:latest not found` | tag doesn't exist (`openjdk` has no `latest`) | use an existing tag, e.g. `eclipse-temurin:21-jre` |
| `COPY failed: file not found in build context` | jar not built, wrong path, or excluded by `.dockerignore` | `mvn package` first; check `<finalName>`/path |
| `no main manifest attribute, in app.jar` | copied the plain jar (`*.jar.original`) or a non-Boot jar | use the Spring Boot repackaged jar |
| `UnsupportedClassVersionError ... class file version 65.0 ... up to 61.0` | compiled for 21, image has 17 | base image Java ≥ compile version |
| `Bind for 0.0.0.0:8081 failed: port is already allocated` | host port in use | another host port, or stop the other container/app |
| Browser can't reach the app though the container runs | forgot `-p`, or used the container port | `-p 8081:8080`, open `localhost:8081` |
| `Unable to determine Dialect without JDBC metadata` / `Connection to localhost:5432 refused` | app in a container uses `localhost` for the DB, or DB not ready | use the service name (`db`), `depends_on: condition: service_healthy` |
| `UnknownHostException: db` | containers not on the same user-defined network | same Compose file or `--network` |
| `password authentication failed for user "postgres"` after changing the password | the volume was initialized with the old password | `docker compose down -v` (deletes data) or `ALTER USER` |
| `/usr/bin/env: 'sh\r': No such file or directory` | `mvnw` with Windows CRLF line endings | LF endings (`.gitattributes`), `chmod +x mvnw` |
| Container exits immediately, `docker ps` empty | the main process ended or crashed | `docker logs <name>` / `docker ps -a` |
| Exit code 137, `"OOMKilled": true` | memory limit too small or heap too big | raise `-m`, set `MaxRAMPercentage` |
| `denied: requested access to the resource is denied` on push | not logged in / wrong namespace | `docker login`, tag as `<your-user>/app` |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Why Docker | Package app + runtime + libs as an image; runs the same everywhere; easy DBs/tools |
| VM vs container | VM = own kernel, GBs, minutes; container = shares host kernel (namespaces + cgroups), MBs, seconds |
| Architecture | CLI → dockerd → containerd → runc; registry (Docker Hub) stores images; OCI standard |
| Image vs container | Image = read-only template (class); container = running instance with writable layer (object) |
| Names | `registry/namespace/repo:tag@digest`; `latest` is just a tag |
| Run options | `-d -it --rm --name -p host:container -e -v --network -m` |
| Base images | `openjdk` deprecated; use `eclipse-temurin`; JDK to build, JRE to run (21-jdk 224.7 MB vs 21-jre 115.5 MB) |
| Dockerfile | `FROM`, `WORKDIR`, `COPY`, `RUN`, `ENV`, `ARG`, `EXPOSE`, `USER`, `ENTRYPOINT`, `CMD` |
| ENTRYPOINT vs CMD | ENTRYPOINT = fixed executable (args appended); CMD = default, replaced by run args; use exec (JSON) form |
| EXPOSE | Documentation only; `-p` publishes |
| Layers | Cached until first changed step; put rarely-changing things first |
| Layered jar | `java -Djarmode=tools -jar app.jar extract --layers --launcher`; dependencies 47 MB vs application 30 KB; `JarLauncher` |
| Multi-stage | Build with JDK + Maven, copy the jar into a JRE image |
| No Dockerfile | `spring-boot:build-image` (Buildpacks, needs Docker); Jib `jib:build` / `buildTar` (no Docker) |
| Networking | `localhost` = the container itself; use service/container names on a user-defined network; `host.docker.internal` for host |
| Volumes | Named volumes keep DB data; bind mounts share host folders |
| Compose | `compose.yaml` services/volumes; `docker compose up -d --build` / `down [-v]`; `depends_on` + `condition: service_healthy` |
| Config | Env vars override properties (`SPRING_DATASOURCE_URL`) |
| JVM | Container-aware since JDK 10/8u191; default heap 25% → set `-XX:MaxRAMPercentage=75`; exit 137 = killed/OOM |
| Publish | `docker login`, `docker tag`, `docker push user/app:tag` |
| Best practice | non-root, pinned base, no secrets in images, `.dockerignore`, logs to stdout |

---

## Check Yourself

1. What does "it works on my machine" mean, and how does Docker fix it?
<details><summary>Answer</summary>The app depends on things that differ between machines (JDK version, OS libraries, config, database versions). Docker packages the app with its runtime and libraries into an image that runs identically wherever Docker runs.</details>

2. Give three differences between a VM and a container.
<details><summary>Answer</summary>A VM has its own guest OS and kernel; a container shares the host kernel. VMs are GBs and start in minutes; containers are MBs and start in seconds. VMs isolate via a hypervisor; containers via Linux namespaces and cgroups.</details>

3. How do Linux containers run on Windows?
<details><summary>Answer</summary>Docker Desktop runs a lightweight Linux VM (WSL2), and the containers run inside it using its Linux kernel.</details>

4. Image vs container — explain with a Java analogy.
<details><summary>Answer</summary>An image is like a class (a read-only template); a container is like an object (a running instance with its own state/writable layer). Many containers can run from one image.</details>

5. What do the four steps printed by `docker run hello-world` describe?
<details><summary>Answer</summary>The client contacts the daemon; the daemon pulls the image from Docker Hub; the daemon creates a container and runs it; the output is streamed back to the client.</details>

6. What does `-p 8081:8080` mean, and what does `EXPOSE 8080` do?
<details><summary>Answer</summary>Host port 8081 forwards to container port 8080. <code>EXPOSE</code> only documents the port; it doesn't publish anything — you still need <code>-p</code>.</details>

7. Why shouldn't you use `FROM openjdk:17`, and what instead?
<details><summary>Answer</summary>The official <code>openjdk</code> image is deprecated (since 2022) and no longer updated (last push March 2024 for 22-jdk). Use a maintained distribution such as <code>eclipse-temurin:17-jre</code>.</details>

8. Why use a JRE image to run the app?
<details><summary>Answer</summary>Running needs no compiler or dev tools; the JRE image is about half the size (21-jre 115.5 MB vs 21-jdk 224.7 MB), so less to download and a smaller attack surface.</details>

9. Write a minimal Dockerfile for `target/rest-demo.jar`.
<details><summary>Answer</summary><pre>FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/rest-demo.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]</pre></details>

10. ENTRYPOINT vs CMD? What happens with `docker run img --server.port=9090` if the image has `ENTRYPOINT ["java","-jar","app.jar"]`?
<details><summary>Answer</summary>ENTRYPOINT is the fixed executable; CMD gives default arguments/command, replaced by arguments after the image name. Here <code>--server.port=9090</code> is appended, so the app starts on 9090 inside the container.</details>

11. Why prefer the exec form `["java","-jar","app.jar"]` over `java -jar app.jar`?
<details><summary>Answer</summary>Exec form makes java PID 1 so it receives SIGTERM from <code>docker stop</code> and shuts down gracefully. Shell form runs it under <code>/bin/sh</code>, which doesn't forward the signal, so Java is killed after the timeout.</details>

12. How does Docker's layer cache work, and why copy `pom.xml` before `src`?
<details><summary>Answer</summary>Each step is a cached layer; Docker reuses cache until the first step whose inputs changed, then rebuilds the rest. Copying <code>pom.xml</code> and downloading dependencies first means code edits don't invalidate the dependency layer.</details>

13. What are Spring Boot's jar layers and how big were they here?
<details><summary>Answer</summary><code>dependencies</code> (47 MB), <code>spring-boot-loader</code> (616 KB), <code>snapshot-dependencies</code> (empty), <code>application</code> (30 KB). Listed with <code>java -Djarmode=tools -jar app.jar list-layers</code>.</details>

14. What is a multi-stage build and what ends up in the final image?
<details><summary>Answer</summary>A Dockerfile with several <code>FROM</code>s: e.g. build with a JDK + Maven, then <code>COPY --from=build</code> the jar into a JRE image. Only the last stage's content is in the final image.</details>

15. Name two ways to build an image without writing a Dockerfile. Which one works without Docker installed?
<details><summary>Answer</summary>Spring Boot Buildpacks (<code>mvn spring-boot:build-image</code>, needs Docker) and Jib (<code>jib:build</code> / <code>jib:buildTar</code>, which work without a Docker daemon — verified here).</details>

16. The app in a container uses `jdbc:postgresql://localhost:5432/students` and fails. Why, and what's the fix?
<details><summary>Answer</summary><code>localhost</code> inside a container is the container itself. Put both containers on the same network and use the DB container/service name (<code>db:5432</code>), or <code>host.docker.internal</code> for a DB on the host.</details>

17. What misleading Hibernate error appears when the database can't be reached?
<details><summary>Answer</summary><code>Unable to determine Dialect without JDBC metadata</code> — it really means Hibernate couldn't get a connection.</details>

18. How does `SPRING_DATASOURCE_URL` reach Spring, and which wins over `application.properties`?
<details><summary>Answer</summary>Relaxed binding maps <code>SPRING_DATASOURCE_URL</code> to <code>spring.datasource.url</code>. Environment variables override <code>application.properties</code>.</details>

19. How do you keep PostgreSQL data when the container is deleted?
<details><summary>Answer</summary>Store <code>/var/lib/postgresql/data</code> in a named volume (<code>-v pgdata:/var/lib/postgresql/data</code>). It survives <code>docker rm</code> and <code>docker compose down</code> (but not <code>down -v</code>).</details>

20. Why isn't `depends_on: [db]` enough, and what fixes it?
<details><summary>Answer</summary>It only waits for the db container to start, not for PostgreSQL to accept connections. Add a <code>healthcheck</code> (<code>pg_isready</code>) and <code>depends_on: db: condition: service_healthy</code>.</details>

21. What does `docker compose down -v` do differently from `down`?
<details><summary>Answer</summary>It also removes the named volumes, deleting the database data.</details>

22. A Spring Boot container with `-m 512m` keeps being killed with exit code 137. What's happening, and what JVM setting matters?
<details><summary>Answer</summary>137 = SIGKILL, typically the kernel's OOM killer (<code>"OOMKilled": true</code>). The JVM is container-aware; the default heap is 25% of the limit. Tune <code>-XX:MaxRAMPercentage</code> (e.g. 75) and leave room for non-heap memory, or raise the limit.</details>

23. How do you publish your image to Docker Hub?
<details><summary>Answer</summary><code>docker login</code>, name/tag it as <code>&lt;your-user&gt;/rest-demo:1.0</code> (<code>docker tag</code>), then <code>docker push &lt;your-user&gt;/rest-demo:1.0</code>.</details>

24. Why must you never put `ENV DB_PASSWORD=secret` in a Dockerfile?
<details><summary>Answer</summary>It's stored in the image and visible to anyone with the image (<code>docker inspect</code>, <code>docker history</code>). Pass secrets at run time (env vars, <code>.env</code> not in Git, secret managers).</details>
