# Cloud Deployment (Spring Boot on AWS)

- **Video:** [starts at 49:30:26](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=178226s)
- **Lecturer's code:** [navinreddy20/clouddeploy](https://github.com/navinreddy20/clouddeploy) (not listed in the video description):
  - `Le-318-Simple Web App Project/simplewebapp` — Spring Boot 3.3.3, Java 17, two endpoints, jar name `simpleapp.jar`.
  - `Le-320-Spring Project with DB/spring-boot-rest` — the Job REST app (Boot 3.2.1, Java 21, JPA + PostgreSQL, Lombok) with **`server.port=5000`**, the port AWS **Elastic Beanstalk** forwards to. So the lecture deploys to **AWS Elastic Beanstalk**, with the database on **Amazon RDS (PostgreSQL)**.
- **Tested here with:** JDK 25, PostgreSQL 18 (a temporary local server standing in for RDS). I have no AWS account access from this machine, so nothing was deployed to AWS. What *was* run for real:
  - both lecturer projects built and run **the way Beanstalk runs them** (`java -jar application.jar`, port 5000, config from environment variables), with real outputs;
  - current AWS facts (Beanstalk platforms, Procfile rules, Free Tier) checked on the official AWS pages on 2026-12-18.

  Console steps and `aws`/`eb` command outputs are described from AWS documentation, not captured here.

---

## 1. What "deploying" means

Until now every app ran on `localhost` — only you could open it. **Deploying** = running the app on a computer that's always on, reachable on the internet, with its database.

| Option | You manage | Example |
|---|---|---|
| Your own server room (on-premises) | everything: hardware, power, network, OS, Java, app | company data centre |
| **Cloud – IaaS** (Infrastructure as a Service) | OS, Java, app, scaling | AWS **EC2**, Azure VMs, Google Compute Engine |
| **Cloud – PaaS** (Platform as a Service) | just the app (+ config) | AWS **Elastic Beanstalk**, Azure App Service, Heroku, Render |
| Containers as a service | a container image | AWS App Runner / ECS Fargate, Google Cloud Run |
| FaaS / serverless | single functions | AWS Lambda |
| SaaS | nothing, you just use it | Gmail, Salesforce |

Cloud = renting computers, storage, databases and networking from a provider **on demand**, paying for what you use, instead of buying hardware.

Big providers: **AWS** (Amazon Web Services, since 2006, largest), **Microsoft Azure**, **Google Cloud (GCP)**. Also Oracle Cloud, DigitalOcean, and simple PaaS hosts (Render, Railway, Fly.io).

C++ comparison: IaaS is like being given a bare Linux box where you compile and run your program yourself; PaaS is like an online judge — you upload the code/binary and it takes care of running it.

---

## 2. Cloud vocabulary (AWS)

| Term | Meaning |
|---|---|
| **Region** | A geographic area with its own data centres (`ap-south-1` = Mumbai, `us-east-1` = N. Virginia). Resources live in one region — if you can't find something in the console, check the region selector. |
| **Availability Zone (AZ)** | One or more separate data centres inside a region (`ap-south-1a`). Spreading across AZs survives a data-centre failure. |
| **EC2** | Elastic Compute Cloud: virtual machines ("instances"), e.g. `t3.micro` (2 vCPU, 1 GiB RAM). |
| **AMI** | Machine image an instance boots from (Amazon Linux 2023, Ubuntu…). |
| **Security group** | A firewall around an instance/database: which ports are open to whom. |
| **Key pair** | SSH key to log in to an EC2 instance. |
| **Elastic Beanstalk** | PaaS: upload a jar, AWS creates and runs the EC2 instance, nginx, load balancer, scaling, monitoring. |
| **RDS** | Relational Database Service: managed PostgreSQL/MySQL/… (backups, patching, failover done by AWS). |
| **S3** | Object storage (files). Beanstalk stores your uploaded versions there. |
| **IAM** | Identity and Access Management: users, roles, permissions. |
| **VPC** | Your private network in AWS; instances and databases are inside it. |
| **ELB / ALB** | Elastic Load Balancing / Application Load Balancer: spreads traffic over instances, health checks. |
| **Auto Scaling group** | Keeps N instances running, adds/removes them based on load. |
| **CloudWatch** | Metrics, logs and alarms. |
| **Route 53 / ACM** | DNS (domains) / free SSL certificates. |

---

## 3. Setting up an AWS account safely

1. Sign up at https://aws.amazon.com (needs a payment card and phone verification).
2. **AWS Free Tier for new accounts** (official pages, checked 2026-12-18). The Free Tier changed for accounts created on or after **15 July 2025**:
   - "you get **$100 in credits** immediately … you can earn **up to $100 more**. That's up to $200 over 6 months."
   - Two plans:
     - **Free plan:** "The account closes on its own **6 months** after you open it or when your credits run out, whichever comes first. You won't be charged unless you convert to a Paid plan." Only selected services are available.
     - **Paid plan:** normal billing once the credits are used up.
   - "30+ AWS services are always free within monthly usage limits."
   - **RDS on the free plan:** "available on **db.t3.micro and db.t4g.micro** instances" for MySQL, **PostgreSQL**, MariaDB and SQL Server Express.
   - Accounts activated **before** 15 July 2025 keep the old **12-month** Free Tier (for RDS: "up to 12 months after your sign-up date").
   - Many older tutorials (including ones from 2024) describe "750 hours of t2.micro for 12 months". That's the legacy tier, so check what your own account shows.
3. **Secure the root user** (the email login): turn on **MFA**, and don't use it for daily work.
4. Create an **IAM user** (or use IAM Identity Center) with console access, for everyday work.
5. **Billing → Budgets:** create a budget, e.g. $5, with an email alert. This is the most important habit for a learner.
6. Choose a **region** near you (Mumbai `ap-south-1` for India) and stay in it.

> Things that cost money if left running: EC2 instances, load balancers, RDS instances, NAT gateways, Elastic IPs not attached to a running instance. Always clean up (section 12).

---

## 4. The lecturer's two projects

### `simplewebapp` (Le-318)

```java
@RestController
public class HelloController {

    @GetMapping("/")
    public String greet() {
        return "Welcome to Telusko";
    }

    @GetMapping("/info")
    public String aboutMain() {
        String os = System.getProperty("os.name");
        String version = System.getProperty("os.version");
        String architecture = System.getProperty("os.arch");
        String javaVersion = System.getProperty("java.version");
        String user = System.getProperty("user.name");
        return "OS: " + os + ",  Version: " + version + ",  Architechture: " + architecture
                + ",  Java Version: " + javaVersion + ",  User: " + user;
    }
}
```

`pom.xml`: Boot 3.3.3, `<java.version>17</java.version>`, and

```xml
<build>
    <finalName>simpleapp</finalName>     <!-- target/simpleapp.jar instead of simplewebapp-0.0.1-SNAPSHOT.jar -->
    ...
</build>
```

`/info` is there to **prove where the app runs**. Real run on my machine:

```
GET /      -> Welcome to Telusko
GET /info  -> OS: Windows 11,  Version: 10.0,  Architechture: amd64,  Java Version: 25.0.5.1,  User: ankit
```

On Beanstalk the same endpoint would show Linux (Amazon Linux 2023), the Corretto version of the platform, and the user the platform runs the app as (`webapp`).

### `spring-boot-rest` (Le-320): the Job app with PostgreSQL

The Job app from the REST/JPA parts: `JobPost` entity (Lombok `@Data`), `JobRepo extends JpaRepository<JobPost, Integer>` with `findByPostProfileContainingOrPostDescContaining`, `JobService`, `JobRestController` (`/jobPosts`, `/jobPost/{id}`, `/jobPosts/keyword/{k}`, POST/PUT/DELETE `/jobPost`, `/load`).

`application.properties`:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/telusko
spring.datasource.username=postgres
spring.datasource.password=12345
spring.datasource.driver-class-name=org.postgresql.Driver
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true

server.port=5000
```

- `server.port=5000` — Elastic Beanstalk's nginx forwards to port 5000 (section 7).
- For the cloud, the `localhost` URL is replaced by the **RDS endpoint** (section 8).
- The `spring-boot-maven-plugin` `<excludes>` Lombok from the jar (Lombok is only needed at compile time). Verified: the built jar contains no Lombok.
- There's a stray `src/main/java/META-INF/MANIFEST.MF` (left by an IDE's "export jar"). Maven ignores non-Java files under `src/main/java`, so it doesn't end up in the jar. The jar's real manifest comes from the Boot plugin.

Building on JDK 25: the plain build failed with Lombok errors (`cannot find symbol` for getters, `constructor JobPost … cannot be applied`) because Boot 3.2.1's default compiler plugin doesn't run Lombok on new JDKs. It built with `-Dlombok.version=1.18.48 -Dmaven.compiler.proc=full -Dmaven-compiler-plugin.version=3.13.0` (same fix as in earlier parts). Result: `target/spring-boot-rest-0.0.1-SNAPSHOT.jar`, 45 MB.

---

## 5. Preparing a Spring Boot app for the cloud

1. **One runnable jar**: `mvn clean package` (fat jar with embedded Tomcat — no separate server to install).
2. **Java version** of the jar ≤ the Java on the server. `simpleapp` (17) runs on Corretto 17/21/25; the Job app (21) needs Corretto **21 or 25**. On a Corretto 17 platform it would crash with `UnsupportedClassVersionError … class file version 65.0 … only recognizes class file versions up to 61.0`.
3. **Port**: the platform decides which port the app must use (Beanstalk Java SE: 5000; EC2: whatever you open).
4. **Configuration outside the jar**: DB URL, user, password differ per environment → **environment variables** (Spring relaxed binding: `SPRING_DATASOURCE_URL` → `spring.datasource.url`, `SERVER_PORT` → `server.port`). Never commit real passwords (the lecturer's `12345` is a local practice password).
5. **Logs to stdout** (Spring's default) — the platform collects them.
6. **A health endpoint**: load balancers check a URL; it must return 200 (section 7).
7. Optional: profiles, e.g. `application-prod.properties` + `SPRING_PROFILES_ACTIVE=prod`.

### Real check: which port variable does Spring read?

```bash
PORT=5000 java -jar application.jar          # -> Tomcat started on port 8080   (PORT is IGNORED)
SERVER_PORT=5000 java -jar application.jar   # -> Tomcat started on port 5000
```

Spring Boot does **not** read a plain `PORT` variable. If Beanstalk's nginx expects 5000 and the app is on 8080, every request returns **502 Bad Gateway**. Fixes: `server.port=5000` (lecturer), the environment property `SERVER_PORT=5000`, or make it flexible:

```properties
server.port=${PORT:5000}       # use PORT if the platform sets it, else 5000
```

---

## 6. Option A: deploy on a plain EC2 virtual machine (IaaS)

You do everything yourself. Good for understanding what a PaaS automates.

**1. Launch an instance** (EC2 → Launch instance):
- AMI **Amazon Linux 2023**, a type marked "Free tier eligible" (e.g. `t3.micro`)
- create a **key pair** (`.pem`), download it
- security group: allow **SSH 22** from *My IP*, and **Custom TCP 8080** from anywhere (or 80)

**2. Copy the jar and connect** (OpenSSH is built into Windows 10/11):

```bash
chmod 400 mykey.pem                                                # Linux/macOS
scp -i mykey.pem target/simpleapp.jar ec2-user@<public-ip>:~/
ssh -i mykey.pem ec2-user@<public-ip>
```

Windows (cmd and PowerShell are the same for `scp`/`ssh`). Lock the key file first, or ssh refuses it with `WARNING: UNPROTECTED PRIVATE KEY FILE!`:

```powershell
icacls mykey.pem /inheritance:r /grant:r "$($env:USERNAME):(R)"
scp -i mykey.pem target\simpleapp.jar ec2-user@<public-ip>:~/
ssh -i mykey.pem ec2-user@<public-ip>
```
```bat
icacls mykey.pem /inheritance:r /grant:r "%USERNAME%:(R)"
```

The default user is `ec2-user` on Amazon Linux and `ubuntu` on Ubuntu.

**3. Install Java and run** (on the instance):

```bash
sudo dnf install -y java-21-amazon-corretto-headless
java -version
java -jar simpleapp.jar                       # stops when you log out
nohup java -jar simpleapp.jar > app.log 2>&1 &   # keeps running after logout
```

Open `http://<public-ip>:8080/info`.

**4. Run it as a service** (starts on boot, restarts on crash), `/etc/systemd/system/simpleapp.service`:

```ini
[Unit]
Description=Simple Spring Boot app
After=network.target

[Service]
User=ec2-user
ExecStart=/usr/bin/java -jar /home/ec2-user/simpleapp.jar
Environment=SERVER_PORT=8080
Restart=always

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now simpleapp
sudo systemctl status simpleapp
journalctl -u simpleapp -f            # logs
```

Still missing compared with Beanstalk: nginx in front, HTTPS, load balancing, auto scaling, health monitoring, rolling updates. A restarted instance also gets a **new public IP** unless you attach an Elastic IP.

---

## 7. Option B: AWS Elastic Beanstalk (what the lecture uses)

You upload the jar; Beanstalk creates and manages the infrastructure.

### Concepts

| Term | Meaning |
|---|---|
| **Application** | Container for everything (`job-app`) |
| **Application version** | One uploaded jar/zip (stored in an S3 bucket Beanstalk creates) |
| **Environment** | A running copy of one version on real resources (`Jobapp-env`), with a URL like `Jobapp-env.eba-xxxx.ap-south-1.elasticbeanstalk.com` |
| **Platform** | OS + runtime: "**Corretto 21** running on 64bit Amazon Linux 2023" |
| Environment tier | **Web server** (HTTP) or Worker (background jobs from a queue) |
| Preset | **Single instance** (cheap, no load balancer, fine for learning) or **High availability** (load balancer + auto scaling) |

### Platforms available now (official list, checked 2026-12-18)

- **Java SE** (runs a jar), "64bit Amazon Linux 2023 v4.14.8" with **Corretto 25, 21, 17, 11, 8**, nginx 1.30.8 as the proxy.
- **Tomcat** (deploys a **WAR**), "64bit Amazon Linux 2023 v5.15.8": Corretto 25/21/17 with Tomcat 11, Corretto 21/17 with Tomcat 10, Corretto 17/11/8 with Tomcat 9.
- Also Docker, Node.js, Python, Go, .NET, PHP, Ruby.

A Spring Boot fat jar → **Java SE** platform. (Tomcat platform = classic WAR packaging, `<packaging>war</packaging>` + `SpringBootServletInitializer`, Tomcat 10+ for Spring Boot 3's `jakarta`.)

### How Beanstalk runs your jar (official docs)

- "If you only provide a single JAR file … Elastic Beanstalk renames your JAR file to `application.jar`, and then runs it using `java -jar application.jar`."
- **nginx** listens on port 80 and forwards to the app on **port 5000** (the `PORT` environment property changes this port). That's why the lecturer sets `server.port=5000` — and why `PORT` alone doesn't help Spring (section 5).
- Need JVM options, a different jar name, or several processes? Upload a **zip source bundle** with a **`Procfile`**:
  ```
  web: java -Xms256m -Xmx512m -jar app.jar
  ```
  Rules: "The command that runs the main JAR in your application must be called `web`, and it must be the first command listed." Processes in the Procfile are restarted automatically if they stop.
- Without a Procfile, Beanstalk looks for `.jar` files only in the root of the bundle; "If it finds none or more than one, the deployment fails."
- A **`Buildfile`** can compile on the server instead of locally (rarely used). Beanstalk does not download Maven dependencies for you — upload the fat jar.
- Upload limit for a source bundle: 500 MB.

Local rehearsal *(real)*, the same command Beanstalk uses:

```bash
cp target/simpleapp.jar application.jar
SERVER_PORT=5000 java -jar application.jar
curl localhost:5000/        # Welcome to Telusko
curl localhost:5000/nope    # 404 {"timestamp":...,"status":404,"error":"Not Found","path":"/nope"}
```

### Step by step in the console (simple app)

1. `mvn clean package` → `target/simpleapp.jar`.
2. Elastic Beanstalk → **Create application**.
3. Environment tier: **Web server environment**. Application name `simpleapp`; the environment name and domain are filled in (check availability).
4. Platform: **Java**, branch **Corretto 17** (or 21/25) on Amazon Linux 2023.
5. Application code: **Upload your code** → version label `v1` → choose `simpleapp.jar`.
6. Presets: **Single instance (free tier eligible)**.
7. Service access: Beanstalk needs a **service role** and an **EC2 instance profile** (`aws-elasticbeanstalk-ec2-role`). If none exists, the console offers to create them (or create them in IAM with the `AWSElasticBeanstalkWebTier` policy). A missing instance profile is the most common first-time error.
8. (Networking, database, instance type: defaults are fine for the simple app.)
9. Environment properties: add `SERVER_PORT = 5000` if your app doesn't set it already.
10. **Submit**. Creation takes a few minutes (events show: S3 bucket, security group, EC2 instance, …). Health turns **Green / OK**.
11. Open the environment URL → "Welcome to Telusko"; `/info` → Linux + Corretto.

**Update the app:** change the code → `mvn package` → environment → **Upload and deploy** → new version label `v2`. You can also roll back to any older version.

### What Beanstalk created for you

EC2 instance(s), security groups, an S3 bucket with your versions, CloudWatch alarms, and for a load-balanced environment an Application Load Balancer and an Auto Scaling group. All of it is defined in a CloudFormation stack — **terminating the environment deletes it all**.

### Health checks

- Single instance: health is based on the instance and the process.
- Load-balanced: the ALB calls a **health check path** (default `/`) and expects **200**.

Real check on the Job app: `GET /` returned **404** (it has no `/` mapping). Behind a load balancer with the default path, the environment would go to **Degraded/Severe** and the target would be marked unhealthy, even though the API works. Set the health check path to `/jobPosts`, or better, add Actuator and use **`/actuator/health`**:

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

### Logs

Environment → **Logs → Request logs → Last 100 lines / Full logs**. On the instance, app stdout is in **`/var/log/web.stdout.log`**, and nginx logs are in `/var/log/nginx/`. With the EB CLI: `eb logs`.

---

## 8. The database: Amazon RDS for PostgreSQL

The app on Beanstalk can't use `localhost:5432` — there's no PostgreSQL on that instance. Create a managed database.

### Two ways

| | Database **inside** the Beanstalk environment | **Separate** RDS instance (recommended) |
|---|---|---|
| Created | Beanstalk config → Database | RDS console |
| Lifetime | **Deleted when the environment is terminated** (unless retention/snapshot is set) | Independent of the app |
| App config | Beanstalk sets `RDS_HOSTNAME`, `RDS_PORT`, `RDS_DB_NAME`, `RDS_USERNAME`, `RDS_PASSWORD` | You set `SPRING_DATASOURCE_*` |

With the first way, Spring can read Beanstalk's variables:

```properties
spring.datasource.url=jdbc:postgresql://${RDS_HOSTNAME:localhost}:${RDS_PORT:5432}/${RDS_DB_NAME:telusko}
spring.datasource.username=${RDS_USERNAME:postgres}
spring.datasource.password=${RDS_PASSWORD:12345}
```

### Creating an RDS PostgreSQL instance

1. RDS → **Create database** → Standard create → **PostgreSQL**.
2. Template **Free tier** / Free plan (instance class `db.t3.micro` or `db.t4g.micro`, ~20 GB gp storage, single-AZ).
3. DB instance identifier `telusko-db`; master username `postgres`; a strong password (store it safely).
4. Connectivity: same **VPC** as Beanstalk. **Public access: No** for real apps. Set it to *Yes* only temporarily if you want to connect from your laptop with pgAdmin/psql, and then allow only your IP.
5. **Additional configuration → Initial database name: `telusko`.** If you leave it empty, no `telusko` database exists, and the app fails with `FATAL: database "telusko" does not exist`.
6. Create (takes several minutes). Copy the **Endpoint**, e.g. `telusko-db.abcdefgh1234.ap-south-1.rds.amazonaws.com`, port 5432.

### Let the app reach the database: security groups

The RDS security group must allow **inbound TCP 5432** from the **Beanstalk instances' security group** (choose the security group as the *source*, not an IP; instance IPs change). If this is missing, the app hangs and then fails with `Connection timed out` / `The connection attempt failed` — which Hibernate reports as the misleading `Unable to determine Dialect without JDBC metadata` (seen in part 22).

### Point the app at RDS

Beanstalk → environment → Configuration → **Updates, monitoring and logging → Environment properties**:

| Name | Value |
|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://telusko-db.abcdefgh1234.ap-south-1.rds.amazonaws.com:5432/telusko` |
| `SPRING_DATASOURCE_USERNAME` | `postgres` |
| `SPRING_DATASOURCE_PASSWORD` | your RDS password |
| `SERVER_PORT` | `5000` (not needed for the lecturer's app) |

Beanstalk restarts the app with these as environment variables, and they override `application.properties`. Then call `/load` once to insert the sample jobs.

SSL: recent RDS PostgreSQL versions require SSL by default (`rds.force_ssl=1`). The PostgreSQL JDBC driver's default `sslmode=prefer` already uses SSL when the server offers it, so the URL works as is. Add `?sslmode=require` to insist on it, or `verify-full` with the RDS CA bundle for full certificate checking.

Better than plain environment properties for passwords: **AWS Secrets Manager** or **SSM Parameter Store**, read at startup (Spring Cloud AWS can load them as properties).

### Real rehearsal: the Job app on port 5000 with config from environment variables

A local PostgreSQL (port 5499) stood in for RDS. The app was started the Beanstalk way, with the datasource only in environment variables:

```bash
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5499/telusko SPRING_DATASOURCE_PASSWORD=x java -jar target/spring-boot-rest-0.0.1-SNAPSHOT.jar
```

Results *(real)*:

```
Tomcat started on port 5000
Started SpringBootRestApplication in 8.868 seconds
GET /jobPosts               -> []                      (fresh database; ddl-auto=update created the table)
GET /load                   -> success
GET /jobPosts               -> 5 jobs, first: {"postId":1,"postProfile":"Software Engineer","postDesc":"Exciting opportunity for a skilled software engineer.","reqExperience":3,"postTechStack":["Java","Spring","SQL","API"]}
GET /jobPosts/keyword/API   -> ids [3, 4]
GET /jobPosts/keyword/api   -> []
GET /jobPost/99             -> 200 {"postId":0,"postProfile":null,"postDesc":null,"reqExperience":null,"postTechStack":null}
POST /jobPost {"postId":6,"postProfile":"Cloud Engineer",...}  -> returns the saved job
DELETE /jobPost/99          -> 200 "Deleted"
GET /load (second time)     -> success, still 6 rows (save() found the existing ids, nothing changed)
GET /                       -> 404
```

Things these show:
- The **environment variables won over `application.properties`** (the file says `localhost:5432` with password `12345`).
- The search only checks profile and description, and is **case-sensitive**. Jobs 1 and 2 have "API" only in their tech stack, so they're not found. `api` finds nothing.
- A missing job returns an **empty object with 200**, and deleting a missing job still says "Deleted". A real API should return 404.
- `List<String> postTechStack` with no `@ElementCollection` became a PostgreSQL **array column**: `post_tech_stack character varying(255)[]`. This is Hibernate 6 behaviour (it would fail on databases without arrays). `spring.jpa.show-sql=true` printed 24 SQL statements in this short session. Turn it off in production.
- `/load` is a **GET that changes data**. Anyone (or any crawler) calling it inserts the sample data. Remove such endpoints before deploying.

---

## 9. Command-line deployment: AWS CLI and EB CLI

Install:
- AWS CLI v2: https://docs.aws.amazon.com/cli/latest/userguide/getting-started-install.html (Windows MSI; Linux `curl … awscli-exe-linux-x86_64.zip` + `sudo ./aws/install`)
- EB CLI: `pip install awsebcli` (Python)

Configure credentials once (an IAM user access key, or `aws configure sso`):

```bash
aws configure            # access key, secret, default region (ap-south-1), output json
aws sts get-caller-identity
```

EB CLI workflow (run in the project folder):

```bash
eb init -p corretto-21 job-app --region ap-south-1     # creates .elasticbeanstalk/config.yml
eb create jobapp-env --single                          # create a single-instance environment
eb setenv SPRING_DATASOURCE_URL=jdbc:postgresql://<endpoint>:5432/telusko SPRING_DATASOURCE_USERNAME=postgres SPRING_DATASOURCE_PASSWORD=<pw>
eb deploy                                              # upload + deploy a new version
eb status
eb health
eb logs
eb open                                                # open the URL in a browser
eb terminate jobapp-env                                # delete the environment and its resources
```

To deploy the jar instead of zipping the whole folder, add to `.elasticbeanstalk/config.yml`:

```yaml
deploy:
  artifact: target/spring-boot-rest-0.0.1-SNAPSHOT.jar
```

Shell notes:
- These commands are the same in bash, cmd and PowerShell.
- Values with `&` or `?` (e.g. a URL with `?sslmode=require`) need quotes in all three shells.
- In PowerShell, use single quotes to avoid `$` expansion: `eb setenv 'SPRING_DATASOURCE_URL=jdbc:postgresql://host:5432/telusko?sslmode=require'`.

---

## 10. Other ways to run a Spring Boot app in the cloud

| Service | What you give it | Notes |
|---|---|---|
| **AWS App Runner** | a container image (ECR) or source repo | simplest container hosting on AWS, HTTPS URL included |
| **AWS ECS on Fargate** | container image | containers without managing servers; more setup (task definitions, ALB) |
| **Amazon EKS** | Kubernetes manifests | full Kubernetes |
| Beanstalk **Docker** platform | `Dockerfile` / `docker-compose.yml` | Beanstalk + your image from part 22 |
| AWS Lambda (+ SnapStart) | a function jar | serverless; Spring Cloud Function / AWS Serverless Java Container |
| **Azure App Service** / Azure Container Apps | jar / image | Azure's PaaS (`az webapp up`, Maven plugin `azure-webapp-maven-plugin`) |
| **Google Cloud Run** | container image | scales to zero; `gcloud run deploy --source .` |
| **Render, Railway, Fly.io, Heroku** | Git repo / Dockerfile | very easy, small free/cheap tiers; they set `PORT` → use `server.port=${PORT:8080}` |

Container route on AWS (using the part 22 image):

```bash
aws ecr create-repository --repository-name rest-demo
aws ecr get-login-password --region ap-south-1 | docker login --username AWS --password-stdin <account-id>.dkr.ecr.ap-south-1.amazonaws.com
docker tag telusko/rest-demo:1.0 <account-id>.dkr.ecr.ap-south-1.amazonaws.com/rest-demo:1.0
docker push <account-id>.dkr.ecr.ap-south-1.amazonaws.com/rest-demo:1.0
# then App Runner / ECS uses this image
```

Jib can push straight to ECR without Docker: `mvn compile jib:build -Dimage=<account-id>.dkr.ecr.ap-south-1.amazonaws.com/rest-demo:1.0`.

---

## 11. Domain, HTTPS, scaling, CI/CD (the next steps)

- **Custom domain:** buy or manage a domain in **Route 53** (or any registrar), then point a CNAME/alias at the Beanstalk URL.
- **HTTPS:** request a free certificate in **ACM** (AWS Certificate Manager), then add an HTTPS listener (443) with it on the environment's **load balancer**. A single-instance environment has no load balancer, so it needs nginx configured with a certificate on the instance (or put CloudFront in front).
- **Scaling:** for a load-balanced environment, set min/max instances and a trigger (e.g. CPU > 70%). This only works because the app is **stateless**: sessions and files don't live on one instance (JWT from part 18 helps; files go to S3).
- **Deployment policies:** All at once, Rolling, Rolling with additional batch, **Immutable**, Blue/green (swap environment URLs) — fewer or zero failed requests during an update.
- **CI/CD:** GitHub Actions on push → `mvn package` → deploy to Beanstalk (e.g. with an action that uploads the jar), or AWS CodePipeline. Jenkins comes later in the video.

---

## 12. Costs and clean-up

When you're done practising:

1. Elastic Beanstalk → environment → **Actions → Terminate environment**. This removes the EC2 instances, the load balancer, the security groups, and an attached DB if it's inside the environment.
2. Then delete the application (it keeps versions in S3).
3. RDS → database → **Delete**. Choose whether to keep a final snapshot. Snapshots cost storage too, and automated backups go with the instance.
4. EC2: terminate leftover instances, release unused **Elastic IPs**, delete unused volumes and snapshots.
5. S3: empty and delete the `elasticbeanstalk-<region>-<account>` bucket if you don't need it.
6. Check **Billing → Bills / Cost Explorer** the next day. Use **Budgets** alerts.

Typical surprises: a forgotten load balancer (charged hourly, even with no traffic), RDS left running, resources in a **different region** than the one you're looking at.

---

## 13. Security checklist

- Root account: MFA, no access keys. Daily work with an IAM user or role; least privilege.
- Security groups: SSH only from your IP (or use **EC2 Instance Connect** / Session Manager); the database reachable **only from the app's security group**, never `0.0.0.0/0`.
- RDS: **not publicly accessible**; strong password; encryption at rest (default on); SSL.
- Secrets in environment properties, Secrets Manager or Parameter Store, never in Git. Rotate any password that was ever committed.
- Remove test endpoints (`/load`), set `spring.jpa.show-sql=false`, use `ddl-auto=validate` (or Flyway/Liquibase migrations) instead of `update` in production.
- Keep platform versions updated (Beanstalk **managed platform updates**).

---

## 14. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| **502 Bad Gateway** from nginx | app not listening on 5000 (Spring ignores `PORT`, real test), or the app crashed | `server.port=5000` / `SERVER_PORT=5000`; check `/var/log/web.stdout.log` |
| Environment health **Severe/Degraded**, but the API works | health check path `/` returns 404 (real: the Job app's `/` → 404) | health check path `/actuator/health` or an existing endpoint |
| Deploy fails: "no .jar file found" / more than one jar | bundle has no jar in its root, or several jars | upload a single jar, or a zip with a `Procfile` |
| `UnsupportedClassVersionError ... 65.0 ... up to 61.0` | jar built for Java 21 on a Corretto 17 platform | choose the platform ≥ `<java.version>` |
| Create fails: instance profile / role errors | `aws-elasticbeanstalk-ec2-role` or service role missing | let the console create them / create in IAM |
| App can't reach RDS: `Connection timed out`, `The connection attempt failed`, "Unable to determine Dialect" | RDS security group doesn't allow 5432 from the app's security group, or different VPC | inbound rule: PostgreSQL 5432, source = Beanstalk instance SG |
| `FATAL: database "telusko" does not exist` | no initial database name set when creating RDS | create the DB (`CREATE DATABASE telusko`) or use the default `postgres` db |
| `FATAL: password authentication failed for user "postgres"` | wrong `SPRING_DATASOURCE_PASSWORD` / username | fix the environment property |
| `no pg_hba.conf entry ... no encryption` | server requires SSL, client disabled it | remove `sslmode=disable`; use `require` |
| Changes to `application.properties` "not applied" | environment properties override the file | change/remove the environment property |
| Data gone after terminating the environment | DB was created inside the Beanstalk environment | use a separate RDS instance or keep a snapshot |
| `WARNING: UNPROTECTED PRIVATE KEY FILE!` / `Permission denied (publickey)` | key file permissions / wrong user | `chmod 400` or `icacls`; user `ec2-user` (Amazon Linux) or `ubuntu` |
| Site unreachable on EC2 | port not open in the security group, or app on another port | add an inbound rule; check `ss -tlnp` on the instance |
| Unexpected bill | resources left running / wrong region | terminate and delete everything; Budgets alert |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Deploy | Run the app on an always-on, internet-reachable machine with its DB |
| Service models | IaaS (EC2: you manage OS/Java), PaaS (Beanstalk: upload jar), containers (App Runner/ECS/Cloud Run), FaaS (Lambda) |
| AWS basics | Region, AZ, EC2, AMI, security group, key pair, VPC, S3, IAM, RDS, ELB, CloudWatch |
| Account | New accounts (since 15 Jul 2025): up to $200 credits, Free plan ends after 6 months / when credits run out; MFA on root; Budgets alert |
| Lecturer's apps | `simpleapp.jar` (`/`, `/info`) and the Job app with `server.port=5000` + PostgreSQL |
| Prepare app | fat jar, Java ≤ platform, port, config via env vars, health endpoint, logs to stdout |
| Port | Beanstalk Java SE: nginx :80 → app :5000. Spring ignores `PORT`; use `server.port=5000` / `SERVER_PORT` / `${PORT:5000}` |
| EC2 manual | key pair, SG (22 + app port), `scp` jar, `dnf install java-21-amazon-corretto-headless`, `nohup` or systemd |
| Beanstalk | Application → versions → environment; platform "Corretto 21 on AL2023"; single instance vs load balanced; uploads → `application.jar` → `java -jar application.jar` |
| Procfile | `web: java ... -jar app.jar` (first entry, named `web`) in a zip bundle |
| Env properties | Become env vars → `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` override the file (verified) |
| Health | ALB checks `/` by default → use `/actuator/health` |
| Logs | Console "Request logs", `/var/log/web.stdout.log`, `eb logs` |
| RDS | PostgreSQL, free plan db.t3.micro/db.t4g.micro; set initial DB name; endpoint in JDBC URL; SG 5432 from app SG; not public |
| Beanstalk DB vars | `RDS_HOSTNAME`, `RDS_PORT`, `RDS_DB_NAME`, `RDS_USERNAME`, `RDS_PASSWORD` (DB inside the env is deleted with it) |
| CLI | `aws configure`; `eb init -p corretto-21`, `eb create --single`, `eb setenv`, `eb deploy`, `eb logs`, `eb terminate` |
| Containers | ECR + App Runner/ECS; Jib `jib:build` pushes without Docker |
| HTTPS | ACM certificate on the load balancer; Route 53 for domains |
| Clean-up | Terminate env, delete app, delete RDS (snapshot?), release EIPs, empty S3, check billing |

---

## Check Yourself

1. What is the difference between IaaS and PaaS? Give an AWS service for each.
<details><summary>Answer</summary>With IaaS you get a virtual machine and manage the OS, Java and app yourself (EC2). With PaaS you upload the app and the platform runs, scales and monitors it (Elastic Beanstalk).</details>

2. What are a region and an Availability Zone?
<details><summary>Answer</summary>A region is a geographic area with its own AWS data centres (e.g. <code>ap-south-1</code> Mumbai). An AZ is a separate data centre (or group) inside a region; using several AZs survives a data-centre outage.</details>

3. What does a new AWS account get today, and when does the free plan end?
<details><summary>Answer</summary>$100 in credits immediately, plus up to $100 more for exploring services (up to $200). The Free plan ends after 6 months or when the credits are used up, whichever comes first; you're not charged unless you upgrade to the Paid plan. (Accounts from before 15 July 2025 keep the old 12-month tier.)</details>

4. Name three things to do right after creating an AWS account.
<details><summary>Answer</summary>Enable MFA on the root user, create an IAM user/Identity Center user for daily work, and create a billing budget with an alert (and pick one region).</details>

5. Why does the lecturer's Job app have `server.port=5000`?
<details><summary>Answer</summary>On the Elastic Beanstalk Java SE platform, nginx listens on port 80 and forwards requests to the app on port 5000.</details>

6. Beanstalk can set a `PORT` environment variable. Is that enough for Spring Boot? What happens otherwise?
<details><summary>Answer</summary>No — Spring Boot ignores <code>PORT</code> (verified: it stayed on 8080). nginx then can't reach the app and returns 502 Bad Gateway. Use <code>server.port=5000</code>, <code>SERVER_PORT=5000</code>, or <code>server.port=${PORT:5000}</code>.</details>

7. What exactly does Beanstalk do with an uploaded single jar?
<details><summary>Answer</summary>It renames it to <code>application.jar</code> and runs <code>java -jar application.jar</code> behind nginx.</details>

8. When do you need a Procfile, and what are its rules?
<details><summary>Answer</summary>When you upload a zip bundle, need JVM options or a different jar name, or run several processes. The main command must be named <code>web</code> and be listed first, e.g. <code>web: java -Xmx512m -jar app.jar</code>.</details>

9. Your jar is compiled for Java 21. Which Beanstalk platform branches can run it?
<details><summary>Answer</summary>Java SE Corretto 21 or Corretto 25 (on Amazon Linux 2023). Corretto 17 would fail with <code>UnsupportedClassVersionError</code>.</details>

10. Name four AWS resources Beanstalk creates for a load-balanced environment.
<details><summary>Answer</summary>EC2 instances, security groups, an Application Load Balancer, an Auto Scaling group (plus an S3 bucket for versions and CloudWatch alarms), all in a CloudFormation stack.</details>

11. The Job app's API works on Beanstalk, but the environment shows "Severe". What's a likely cause?
<details><summary>Answer</summary>The load balancer's health check calls <code>/</code>, which returns 404 for this app (verified). Change the health check path to <code>/actuator/health</code> (with Actuator) or an existing endpoint.</details>

12. Where do you find your app's logs on Beanstalk?
<details><summary>Answer</summary>Environment → Logs (last 100 lines / full logs), on the instance in <code>/var/log/web.stdout.log</code>, or with <code>eb logs</code>.</details>

13. How does the app on Beanstalk get the RDS URL and password without changing `application.properties`?
<details><summary>Answer</summary>Set environment properties <code>SPRING_DATASOURCE_URL</code>, <code>SPRING_DATASOURCE_USERNAME</code>, <code>SPRING_DATASOURCE_PASSWORD</code>. Beanstalk passes them as environment variables, and Spring's relaxed binding makes them override the file (verified locally).</details>

14. The app on Beanstalk times out connecting to RDS. What do you check first?
<details><summary>Answer</summary>The RDS security group: it must allow inbound TCP 5432 from the Beanstalk instances' security group, and both must be in the same VPC.</details>

15. What is the risk of creating the database inside the Beanstalk environment?
<details><summary>Answer</summary>It's tied to the environment's lifecycle — terminating the environment deletes the database (unless retention/snapshot is configured). A separate RDS instance survives.</details>

16. You created RDS without an initial database name. What error does the app get, and how do you fix it?
<details><summary>Answer</summary><code>FATAL: database "telusko" does not exist</code>. Create it (<code>CREATE DATABASE telusko</code>) or point the URL at an existing database.</details>

17. What environment variables does Beanstalk set for a database created inside the environment, and how would you use them in Spring?
<details><summary>Answer</summary><code>RDS_HOSTNAME</code>, <code>RDS_PORT</code>, <code>RDS_DB_NAME</code>, <code>RDS_USERNAME</code>, <code>RDS_PASSWORD</code>; e.g. <code>spring.datasource.url=jdbc:postgresql://${RDS_HOSTNAME}:${RDS_PORT}/${RDS_DB_NAME}</code>.</details>

18. List the steps to deploy a jar to a plain EC2 instance.
<details><summary>Answer</summary>Launch an instance (AL2023, key pair, security group with 22 and the app port), <code>scp</code> the jar, <code>ssh</code> in, install Corretto (<code>dnf install java-21-amazon-corretto-headless</code>), run with <code>nohup java -jar</code> or a systemd service, then open <code>http://&lt;public-ip&gt;:port</code>.</details>

19. Which EB CLI commands create, update and delete an environment?
<details><summary>Answer</summary><code>eb init</code> (once), <code>eb create &lt;env&gt;</code>, <code>eb deploy</code>, <code>eb terminate &lt;env&gt;</code>; plus <code>eb setenv</code>, <code>eb logs</code>, <code>eb status</code>, <code>eb open</code>.</details>

20. Name two problems in the lecturer's Job app to fix before putting it on the internet.
<details><summary>Answer</summary>Any two of: <code>GET /load</code> modifies data and is open to anyone; a missing job returns 200 with an empty object (should be 404); delete of a missing id says "Deleted"; <code>show-sql=true</code> and <code>ddl-auto=update</code> in production; password in the properties file; case-sensitive search that ignores the tech stack.</details>

21. How do you add HTTPS to a Beanstalk app?
<details><summary>Answer</summary>Get a free certificate from AWS Certificate Manager (for your domain in Route 53 or elsewhere) and add an HTTPS (443) listener with it on the environment's load balancer.</details>

22. What must you delete after practising, to avoid charges?
<details><summary>Answer</summary>Terminate the Beanstalk environment (and delete the application), delete the RDS instance (and unneeded snapshots), terminate EC2 instances, release Elastic IPs, empty/delete the Beanstalk S3 bucket — in every region you used — then check Billing.</details>
