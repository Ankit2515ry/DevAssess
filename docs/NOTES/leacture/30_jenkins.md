# Jenkins

- **Video:** [starts at 58:56:44](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=212204s)
- **Lecturer's material:** none for Jenkins.
  - The lecturer's DevOps notes ([hacker123shiva/DevOps-with-AWS](https://github.com/hacker123shiva/DevOps-with-AWS), [navinreddy20/devops-notes](https://github.com/navinreddy20/devops-notes)) mention it only in the course outline: "Jenkins: Build and Deployment Automation, Jenkins Pipelines, Multi-Branch Pipelines" and "Project with Jenkins → Docker → Kubernetes".
  - Their DevOps workflow diagram: `Code Repository → Build (Jenkins) → Testing → Deployment (Docker/K8s) → Monitoring`.
  - The `extra-learning` branch and all navinreddy20 / telusko-aliens repos were searched; none has a Jenkins file.
- **How these notes were made:** they cover those outline topics from the official documentation ([jenkins.io/doc](https://www.jenkins.io/doc/)), applied to the Spring Boot projects from earlier parts. Nothing here was run.
- **Versions** checked on updates.jenkins.io (December 2026): **LTS 2.580.3**, weekly 2.595.

---

## 1. CI and CD

The lecturer's DevOps flow:
```
[Developers] → [Git repo (GitHub)] → [Build (Jenkins)] → [Test] → [Deploy (Docker/K8s)] → [Monitor]
```

| Term | Meaning |
|---|---|
| **Continuous Integration (CI)** | every push is automatically **built and tested** (`mvn verify`), so broken code is found within minutes, not at release time |
| **Continuous Delivery** | every green build produces a **release-ready artifact** and can be deployed with one click / approval |
| **Continuous Deployment** | every green build is deployed to production **automatically**, without a human step |
| **Pipeline** | the automated sequence: checkout → build → test → package → publish → deploy |

**Before CI:**
- developers merged rarely ("integration hell");
- someone built the release on their own laptop;
- "works on my machine".

**With CI:**
- small, frequent merges;
- the same clean build every time on a server;
- fast feedback (failing test → red build → notification).

---

## 2. What Jenkins is

- An open-source **automation server** written in **Java**.
- Started as **Hudson** at Sun (Kohsuke Kawaguchi, 2004–05), renamed **Jenkins** in 2011 after a dispute with Oracle.
- Its strength is about **2,000 plugins**: Git, Maven, Docker, Kubernetes, Slack, AWS, SonarQube, Ansible…
- It is self-hosted: you run and maintain it.

| | Jenkins | GitHub Actions / GitLab CI |
|---|---|---|
| Hosting | you run it (server, VM, container, K8s) | hosted by the platform (self-hosted runners possible) |
| Config | Jenkinsfile (Groovy DSL) + UI + plugins | YAML in the repo |
| Flexibility | huge (any SCM, any tool, plugins) | tied to the platform, simpler |
| Maintenance | you patch Jenkins, plugins, agents | mostly none |

Jenkins remains very common in companies, especially with many existing jobs, on-prem systems, or special requirements.

---

## 3. Architecture

```
            ┌───────────────────────────────┐
 Browser ──►│ Jenkins controller (:8080)    │  UI, config, scheduling, job history, plugins
 Webhooks ─►│ JENKINS_HOME = all state      │
            └───────┬───────────────┬───────┘
                    │ (SSH / inbound agent / K8s pod)
              ┌─────▼────┐    ┌─────▼─────┐
              │ agent 1  │    │ agent 2   │   executors run the builds (JDK, Maven, Docker installed)
              │ label:   │    │ label:    │
              │ linux    │    │ docker    │
              └──────────┘    └───────────┘
```

| Term | Meaning |
|---|---|
| **Controller** (formerly "master") | the Jenkins server: UI, configuration, queue, results |
| **Agent** (formerly "slave") | machine/container that runs build steps; selected by **label** |
| **Executor** | a build slot on a node (e.g. 2 executors = 2 builds in parallel) |
| **Job / Project** | a configured task (freestyle, pipeline, multibranch …) |
| **Build** | one run of a job (#1, #2 …) with console log, status, artifacts |
| **Workspace** | directory where a build checks out and builds code |
| **JENKINS_HOME** | `/var/lib/jenkins` (Linux package): jobs, builds, plugins, secrets; **back this up** |
| **Plugin** | extension; managed in *Manage Jenkins → Plugins* |

**Best practice:** set the controller's own executors to **0** and build on agents. Builds then can't harm the controller, and agents can be thrown away.

---

## 4. Installing Jenkins

Jenkins needs a **supported Java** on the controller and agents. Recent lines require Java 17 or 21; check the *Java Support Policy* page for your version.

**Linux (Amazon Linux / RHEL), following the official redhat-stable repo instructions:**
```bash
sudo wget -O /etc/yum.repos.d/jenkins.repo https://pkg.jenkins.io/redhat-stable/jenkins.repo
sudo rpm --import https://pkg.jenkins.io/redhat-stable/jenkins.io-2023.key   # use the key named on pkg.jenkins.io
sudo dnf install -y java-21-amazon-corretto-headless jenkins
sudo systemctl enable --now jenkins
sudo systemctl status jenkins
```
- **Ubuntu:** add the `debian-stable` repo from pkg.jenkins.io, then `sudo apt install fontconfig openjdk-21-jre jenkins`.
- The signing-key file name changes over time; copy the current commands from [jenkins.io/doc/book/installing/linux](https://www.jenkins.io/doc/book/installing/linux/).

**Docker:**
```bash
docker run -d --name jenkins -p 8080:8080 -p 50000:50000 \
  -v jenkins_home:/var/jenkins_home jenkins/jenkins:lts-jdk21
```
Port 50000 is for inbound agents; the volume keeps `JENKINS_HOME`.

**Windows / quick local try:** download `jenkins.war`, then in any shell:
```
java -jar jenkins.war --httpPort=8080
```
This works the same in Linux, Command Prompt and PowerShell. A Windows MSI installer that runs Jenkins as a service also exists.

**First start:**
1. Open `http://<server>:8080`. On EC2, allow **8080** in the security group, preferably only from your IP.
2. **Unlock Jenkins** with the initial admin password:
   ```bash
   sudo cat /var/lib/jenkins/secrets/initialAdminPassword          # Linux package
   docker exec jenkins cat /var/jenkins_home/secrets/initialAdminPassword
   ```
   On Windows, `java -jar` prints it in the console and stores it in `%USERPROFILE%\.jenkins\secrets\initialAdminPassword`.
3. **Install suggested plugins** (Git, Pipeline, Credentials, …).
4. Create the first admin user and set the Jenkins URL.

---

## 5. Global tool configuration

*Manage Jenkins → Tools*:
- **JDK** (name e.g. `jdk21`);
- **Maven** (`maven3`, "install automatically" from Apache);
- **Git**.

Pipelines then use `tools { maven 'maven3'; jdk 'jdk21' }`. Alternatively, install the tools directly on the agent, or run builds inside a Docker image (§11).

Useful plugins for Java projects:
- Git, GitHub;
- Pipeline (workflow-aggregator), Pipeline Stage View;
- JUnit (test reports);
- JaCoCo or Coverage;
- Docker Pipeline;
- Credentials Binding;
- SSH Agent;
- Ansible;
- SonarQube Scanner;
- Email Extension / Slack Notification.

---

## 6. Freestyle job: the classic UI way

*New Item → Freestyle project*:
1. **Source Code Management → Git:** the repo URL (e.g. your Spring Boot project), branch `*/main`, credentials if private.
2. **Build Triggers** (§8): e.g. *GitHub hook trigger for GITScm polling*, or *Poll SCM* `H/5 * * * *`.
3. **Build Steps →** *Invoke top-level Maven targets*: goals `clean verify`, Maven `maven3`. Or *Execute shell*: `mvn -B clean verify`.
4. **Post-build Actions:**
   - *Publish JUnit test result report* → `**/target/surefire-reports/*.xml`;
   - *Archive the artifacts* → `target/*.jar`.
5. **Save → Build Now → Console Output.** The build is shown as success (green), unstable (yellow: tests failed but the build ran) or failed (red).

**Limits of freestyle jobs:**
- the configuration lives only in Jenkins's UI and XML, not in Git;
- hard to review, copy or version;
- complex flows (parallel steps, approvals) are awkward.

Hence **Pipeline as Code**.

---

## 7. Pipeline as code: the Jenkinsfile

A **Jenkinsfile** is committed to the repo root and describes the pipeline in a Groovy-based DSL. There are two syntaxes:
- **Declarative** (recommended, structured): `pipeline { … }`.
- **Scripted** (full Groovy, older): `node { … }`.

**Spring Boot CI pipeline (declarative):**
```groovy
pipeline {
    agent any                                   // or: agent { label 'linux' }

    tools {
        jdk   'jdk21'                           // names from Manage Jenkins → Tools
        maven 'maven3'
    }

    environment {
        APP_NAME = 'quiz-service'
    }

    options {
        timeout(time: 30, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '20'))
        timestamps()
    }

    triggers {
        pollSCM('H/5 * * * *')                  // or a GitHub webhook (§8)
    }

    stages {
        stage('Checkout') {
            steps { checkout scm }              // the repo that contains this Jenkinsfile
        }
        stage('Build & Test') {
            steps { sh 'mvn -B clean verify' }  // Windows agents: bat 'mvn -B clean verify'
            post {
                always { junit 'target/surefire-reports/*.xml' }
            }
        }
        stage('Package') {
            steps { archiveArtifacts artifacts: 'target/*.jar', fingerprint: true }
        }
    }

    post {
        success { echo "Build ${env.BUILD_NUMBER} OK" }
        failure { echo "Build failed: ${env.BUILD_URL}" }   // mail/slackSend in real setups
        always  { cleanWs() }                               // Workspace Cleanup plugin
    }
}
```
*New Item → Pipeline → Pipeline script from SCM →* Git URL, script path `Jenkinsfile`.

| Directive | Purpose |
|---|---|
| `agent` | where to run: `any`, `none`, `{ label 'x' }`, `{ docker { image '…' } }` |
| `stages` / `stage` / `steps` | the structure shown in the stage view |
| `sh` / `bat` / `powershell` | run shell commands (Linux / Windows CMD / PowerShell agents) |
| `environment` | env vars (also `credentials('id')`) |
| `tools` | put configured JDK/Maven on PATH |
| `parameters` | build inputs (string, choice, booleanParam) → `params.X` |
| `when` | conditional stage (`branch 'main'`, `expression { … }`) |
| `parallel` | run stages at the same time |
| `input` | wait for human approval |
| `post` | `always`, `success`, `failure`, `unstable`, `changed`, `cleanup` |
| `options` | timeout, retry, discarder, timestamps, `disableConcurrentBuilds()` |
| `triggers` | `pollSCM`, `cron`, `upstream` |

Built-in variables include `env.BUILD_NUMBER`, `env.BUILD_URL`, `env.JOB_NAME`, `env.BRANCH_NAME` (multibranch), `env.GIT_COMMIT` and `env.WORKSPACE`. *Pipeline Syntax* (the snippet generator) in the job menu creates step code for you.

**Scripted** equivalent, for recognition:
```groovy
node('linux') {
    stage('Checkout') { checkout scm }
    stage('Build')    { sh 'mvn -B clean verify' }
}
```

---

## 8. Triggers: when builds start

| Trigger | How | Note |
|---|---|---|
| Manual | *Build Now* / *Build with Parameters* | |
| **Webhook** | GitHub repo → Settings → Webhooks → `http://<jenkins>/github-webhook/` (content type JSON); job: *GitHub hook trigger for GITScm polling* | instant; Jenkins must be reachable from GitHub |
| Poll SCM | `H/5 * * * *` | Jenkins asks Git every ~5 min; no inbound access needed |
| Periodic | `H 2 * * *` | nightly builds |
| Upstream | "build after other projects are built" | chain jobs |

The schedule uses cron syntax (part 28 §24) with Jenkins's **`H`** ("hash"): a stable pseudo-random value per job. `H/5` spreads jobs across the interval, so 100 jobs don't all start at minute 0.

---

## 9. Credentials

Never hard-code passwords, tokens or keys in the Jenkinsfile.

1. Add them in *Manage Jenkins → Credentials* (types: username/password, secret text, SSH private key, secret file).
2. Reference them by **ID**:
```groovy
environment {
    DOCKERHUB = credentials('dockerhub-creds')      // username/password → DOCKERHUB_USR, DOCKERHUB_PSW
}
steps {
    sh 'echo "$DOCKERHUB_PSW" | docker login -u "$DOCKERHUB_USR" --password-stdin'
    withCredentials([string(credentialsId: 'sonar-token', variable: 'SONAR_TOKEN')]) {
        sh 'mvn sonar:sonar -Dsonar.token=$SONAR_TOKEN'
    }
    sshagent(['ec2-deploy-key']) {
        sh 'scp -o StrictHostKeyChecking=no target/app.jar ec2-user@10.0.1.5:/opt/app/'
    }
}
```
- Jenkins masks secrets (`****`) in the console log.
- Use **single quotes** in `sh '…'`, so the *shell* expands `$VAR`. With Groovy double quotes `"…$VAR…"`, Groovy inserts the secret into the command string, and Jenkins warns about insecure interpolation.

---

## 10. A full CI/CD pipeline for a Spring Boot service

This connects Docker (part 22), cloud (part 23), Ansible (part 29) and Terraform (part 31):

```groovy
pipeline {
    agent { label 'docker' }
    parameters {
        choice(name: 'ENV', choices: ['dev', 'qa', 'prod'], description: 'Target environment')
    }
    environment {
        IMAGE = "mydockerid/quiz-service"
        TAG   = "${env.BUILD_NUMBER}"
    }
    stages {
        stage('Build & Unit test') {
            steps { sh './mvnw -B clean verify' }
            post  { always { junit 'target/surefire-reports/*.xml' } }
        }
        stage('Quality gate') {                       // optional: SonarQube
            steps {
                withSonarQubeEnv('sonar') { sh './mvnw -B sonar:sonar' }
            }
        }
        stage('Docker image') {
            steps {
                sh 'docker build -t $IMAGE:$TAG -t $IMAGE:latest .'
                withCredentials([usernamePassword(credentialsId: 'dockerhub-creds',
                                 usernameVariable: 'U', passwordVariable: 'P')]) {
                    sh 'echo "$P" | docker login -u "$U" --password-stdin && docker push $IMAGE:$TAG && docker push $IMAGE:latest'
                }
            }
        }
        stage('Infrastructure') {                     // Terraform (part 31)
            when { expression { params.ENV != 'prod' } }
            steps {
                dir('infra') {
                    sh 'terraform init -input=false'
                    sh 'terraform workspace select -or-create $ENV'
                    sh 'terraform apply -auto-approve -var-file=$ENV.tfvars'
                }
            }
        }
        stage('Approve prod') {
            when { expression { params.ENV == 'prod' } }
            steps { input message: 'Deploy to PRODUCTION?', ok: 'Deploy' }
        }
        stage('Deploy') {                             // Ansible (part 29)
            steps {
                sshagent(['ansible-key']) {
                    sh 'ansible-playbook -i inventories/$ENV deploy.yml -e image_tag=$TAG'
                }
            }
        }
        stage('Smoke test') {
            steps { sh 'curl -fsS http://$ENV.quiz.example.com/actuator/health' }
        }
    }
    post {
        failure { echo 'notify the team (mail / Slack)' }
        always  { sh 'docker logout || true' }
    }
}
```
**Why each stage:**
- **Unit tests** fail fast.
- **Quality gate** blocks bad code.
- An **immutable image** tagged with the build number: you deploy exactly what was tested, and you can roll back by tag.
- **Infrastructure** as code (`-or-create` on `workspace select` needs Terraform ≥ 1.4).
- **Manual approval** before production makes this *continuous delivery*. Removing it makes it *continuous deployment*.
- **Configuration and deployment** via Ansible.
- A **smoke test** of the health endpoint.

---

## 11. Agents in practice

**Static agent over SSH:**
- On the agent, install Java and the build tools.
- Create a `jenkins` user with the controller's public key in `~/.ssh/authorized_keys`.
- In Jenkins: *Manage Jenkins → Nodes → New node* → "Launch agents via SSH" with a credential.
- Set a label (`linux`, `docker`) and the number of executors.

**Inbound agent:** the agent connects *to* the controller (port 50000, or WebSocket). Useful when the controller can't reach the agent.

**Docker agent per stage:** no tools to install on the agent except Docker.
```groovy
pipeline {
    agent none
    stages {
        stage('Build') {
            agent { docker { image 'maven:3.9-eclipse-temurin-21'; args '-v $HOME/.m2:/root/.m2' } }
            steps { sh 'mvn -B clean verify' }
        }
        stage('Frontend') {
            agent { docker { image 'node:22' } }
            steps { sh 'npm ci && npm test' }
        }
    }
}
```
**Kubernetes plugin:** each build gets a fresh pod, which is deleted afterwards. This fits the course's "Jenkins → Docker → Kubernetes" project.

---

## 12. Multibranch pipelines and pull requests

*New Item → Multibranch Pipeline*: point it at a repository.
- Jenkins **discovers every branch (and PR) that has a Jenkinsfile** and creates a sub-job for each.
- New branches are picked up automatically; deleted ones are removed.
- With the GitHub Branch Source plugin, PR builds report ✔/✘ back to GitHub. Branch protection can then require a green build before merging (part 5 Git workflow).
- In the Jenkinsfile, `when { branch 'main' }` restricts deploy stages to `main`, so feature branches only build and test.
- An **Organization Folder** does the same for every repo in a GitHub organization.

---

## 13. Shared libraries

Many services (question-service, quiz-service, gateway… from part 26) need almost the same pipeline. A **shared library**:
- is a Git repo with `vars/*.groovy`;
- is registered in *Manage Jenkins → System → Global Pipeline Libraries*;
- turns each Jenkinsfile into a few lines:

```groovy
// vars/springBootPipeline.groovy in the library repo
def call(Map cfg) {
    pipeline {
        agent any
        stages {
            stage('Build') { steps { sh './mvnw -B clean verify' } }
            stage('Image') { steps { sh "docker build -t ${cfg.image}:${env.BUILD_NUMBER} ." } }
        }
    }
}
```
```groovy
// Jenkinsfile in each service
@Library('company-pipelines') _
springBootPipeline(image: 'mydockerid/quiz-service')
```

---

## 14. Administration and security

- **Security:**
  - keep "Logged-in users can do anything" off for teams; use **Matrix-based security** or role strategies, or SSO (LDAP/GitHub/OIDC);
  - don't expose Jenkins to the internet without HTTPS (reverse proxy) and authentication.
- **Updates:**
  - Jenkins and plugins get frequent security advisories ([jenkins.io/security](https://www.jenkins.io/security/));
  - use **LTS** in production and update regularly;
  - fewer plugins means a smaller attack surface.
- **Backups:** back up `JENKINS_HOME` (or at least `jobs/*/config.xml`, `credentials.xml`, `secrets/`, `plugins`).
- **Configuration as Code (JCasC):** describe Jenkins's own configuration in YAML, so the server is reproducible, like Terraform for Jenkins.
- **Script console** (*Manage Jenkins → Script Console*) runs arbitrary Groovy as the Jenkins process: admins only.
- **Blue Ocean** (the older modern UI) is no longer developed. Use the default UI with the Pipeline Stage View / Pipeline Graph View plugins.
- **CLI / REST:**
  - `http://<jenkins>/job/<name>/build?token=…` triggers a job remotely;
  - `jenkins-cli.jar` scripts administration.

---

## 15. Jenkins with Git and Maven: what happens under the hood

1. The trigger fires (webhook / poll).
2. The controller queues the build and assigns an **executor** on an agent that matches the label.
3. The agent **checks out** the commit into the workspace (`git fetch` + `checkout <sha>`).
4. Steps run as the agent's OS user (`jenkins`):
   - `mvn` downloads dependencies into `~/.m2` (cache it!), compiles, runs Surefire tests, packages the jar.
   - The exit code of each `sh` step decides success: **non-zero = fail**. This is the same rule as shell scripts in part 28.
5. Post actions publish test reports and artifacts, and notify.
6. The build record (log, result, artifacts) is stored in `JENKINS_HOME/jobs/<job>/builds/<n>/`.

---

## 16. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| Can't open `http://ip:8080` | security group / firewall / service down | open 8080 (to your IP); `systemctl status jenkins`; `journalctl -u jenkins` |
| Jenkins won't start after a Java update | unsupported Java version | install a supported JDK; set it in the service config |
| `mvn: command not found` / `JAVA_HOME is not defined correctly` | tool not on the agent or not in `tools {}` | configure in *Tools* + `tools { maven 'maven3' }`, or use a Docker agent |
| `Permission denied` running `./mvnw` | wrapper lost its x bit (e.g. committed from Windows) | `git update-index --chmod=+x mvnw`, or `sh 'chmod +x mvnw'` |
| `docker: permission denied … /var/run/docker.sock` | `jenkins` user not in the docker group | `sudo usermod -aG docker jenkins` + restart Jenkins (part 28 §16) |
| `Host key verification failed` in ssh/scp steps | unknown host in `known_hosts` | add the host key to the agent's `known_hosts` (better than `StrictHostKeyChecking=no`) |
| Webhook builds never start | GitHub can't reach Jenkins / wrong URL / trigger not enabled | URL `…/github-webhook/` (trailing slash); check GitHub "Recent Deliveries"; enable the trigger |
| `WorkflowScript: … expected …` | Jenkinsfile syntax | *Pipeline Syntax → Declarative Directive Generator*; *Replay* to try fixes |
| `Scripts not permitted to use method …` | Groovy sandbox (script security) | avoid the method, or an admin approves it in *In-process Script Approval* |
| Build stuck "Waiting for next available executor" | no agent with that label / all busy / 0 executors | check labels and agent status, add executors/agents |
| Disk full on the controller | old builds and artifacts | `buildDiscarder(logRotator(...))`, `cleanWs()` |

---

## Quick Revision

| Concept | One-liner |
|---|---|
| CI | build and test every push automatically |
| Continuous delivery / deployment | always deployable, with approval / deployed automatically |
| Jenkins | open-source Java automation server (from Hudson, 2011), huge plugin ecosystem |
| Controller / agent / executor | UI and scheduling / machine that builds (by label) / build slot |
| `JENKINS_HOME` | all state (`/var/lib/jenkins`); back it up |
| Install | package repo + Java, Docker `jenkins/jenkins:lts-jdk21`, or `java -jar jenkins.war` |
| Unlock | `secrets/initialAdminPassword` |
| Freestyle job | UI-configured: SCM, trigger, build step, post-build |
| Jenkinsfile | pipeline as code in the repo; declarative `pipeline { agent stages steps post }` |
| Key directives | `agent`, `tools`, `environment`, `parameters`, `when`, `parallel`, `input`, `post`, `options`, `triggers` |
| Triggers | webhook (`/github-webhook/`), Poll SCM `H/5 * * * *`, periodic, upstream |
| Credentials | stored by ID; `credentials()`, `withCredentials`, `sshagent`; single-quoted `sh` |
| Reports | `junit 'target/surefire-reports/*.xml'`, `archiveArtifacts 'target/*.jar'` |
| Agents | SSH, inbound, Docker per stage, Kubernetes pods |
| Multibranch | a job per branch/PR with a Jenkinsfile; `when { branch 'main' }` |
| Shared library | common pipeline code reused via `@Library` |
| Security | LTS + plugin updates, RBAC/SSO, HTTPS, few plugins, JCasC |

---

## Check Yourself

1. Explain CI, continuous delivery and continuous deployment in one sentence each.
<details><summary>Answer</summary>CI: every change is automatically built and tested. Continuous delivery: every passing build yields a deployable artifact, and release is one approved click. Continuous deployment: every passing build goes to production automatically.</details>

2. What is the difference between the Jenkins controller and an agent? Why set controller executors to 0?
<details><summary>Answer</summary>The controller hosts the UI, configuration, scheduling and history. Agents run the build steps. With 0 executors on the controller, builds can't consume its resources or tamper with <code>JENKINS_HOME</code>; agents are isolated and replaceable.</details>

3. Where do you find the password to unlock a fresh Jenkins?
<details><summary>Answer</summary>In <code>JENKINS_HOME/secrets/initialAdminPassword</code>: <code>/var/lib/jenkins/...</code> for the Linux package, <code>/var/jenkins_home/...</code> in Docker, or printed in the console with <code>java -jar jenkins.war</code>.</details>

4. Why prefer a Jenkinsfile over a freestyle job?
<details><summary>Answer</summary>The pipeline is versioned in Git with the code, reviewable in pull requests, reproducible, and supports stages, parallel steps, approvals and multibranch builds. Freestyle configuration lives only in the Jenkins UI/XML.</details>

5. Write a minimal declarative pipeline that builds a Maven project and publishes test results.
<details><summary>Answer</summary><code>pipeline { agent any; stages { stage('Build') { steps { sh 'mvn -B clean verify' } } }; post { always { junit 'target/surefire-reports/*.xml' } } }</code>, written over multiple lines without the semicolons.</details>

6. Webhook vs Poll SCM?
<details><summary>Answer</summary>A webhook: GitHub calls <code>http://jenkins/github-webhook/</code> on each push, so builds start instantly, but Jenkins must be reachable from GitHub. Poll SCM: Jenkins checks Git on a schedule (<code>H/5 * * * *</code>), which is slower and creates load, but needs no inbound access.</details>

7. What does `H` mean in `H/5 * * * *`?
<details><summary>Answer</summary>A hash-based value per job, so jobs with the same schedule are spread over the interval instead of all starting at the same minute.</details>

8. How do you use a Docker Hub password in a pipeline safely?
<details><summary>Answer</summary>Store it as a username/password credential and use <code>withCredentials([usernamePassword(credentialsId: 'dockerhub-creds', usernameVariable: 'U', passwordVariable: 'P')])</code>, or <code>environment { D = credentials('dockerhub-creds') }</code>. Use a single-quoted <code>sh 'echo "$P" | docker login -u "$U" --password-stdin'</code>. Jenkins masks it in logs.</details>

9. Why single quotes in `sh '… $PASSWORD …'`?
<details><summary>Answer</summary>With single quotes the shell expands the variable at runtime from the environment. With Groovy double quotes the secret is interpolated into the command string by Groovy, where it can leak (Jenkins warns about this).</details>

10. What do `post { always / success / failure }` do?
<details><summary>Answer</summary>They run after the stages (or a stage) depending on the result: always, only on success, or only on failure. Typical uses are publishing test reports, notifications and workspace cleanup.</details>

11. How do you require a human approval before production?
<details><summary>Answer</summary>A stage with <code>input message: 'Deploy to PRODUCTION?'</code>, often guarded by <code>when { branch 'main' }</code> or a parameter. That makes the pipeline continuous delivery rather than continuous deployment.</details>

12. Why tag Docker images with `BUILD_NUMBER` (or the Git SHA) instead of only `latest`?
<details><summary>Answer</summary>The tag identifies exactly which tested build is running, allows rollbacks to a known tag, and avoids "latest" silently changing between environments.</details>

13. What is a multibranch pipeline?
<details><summary>Answer</summary>A job that scans a repository and creates a pipeline for every branch and pull request containing a Jenkinsfile, reporting results back to GitHub. Combined with <code>when { branch 'main' }</code>, feature branches are only built and tested while <code>main</code> is also deployed.</details>

14. A build fails with `docker: permission denied … docker.sock`. Fix?
<details><summary>Answer</summary>Add the <code>jenkins</code> user to the <code>docker</code> group (<code>sudo usermod -aG docker jenkins</code>) and restart Jenkins so the new group membership applies, or use a dedicated Docker agent.</details>

15. How does Jenkins decide a `sh` step failed?
<details><summary>Answer</summary>By its exit code: non-zero fails the step and the build. This is why failing <code>mvn</code> tests fail the build, and why scripts should use <code>set -e</code> and return proper exit codes.</details>

16. Name two ways to run builds without installing Maven/JDK on every agent.
<details><summary>Answer</summary>A Docker agent per stage (<code>agent { docker { image 'maven:3.9-eclipse-temurin-21' } }</code>), the Kubernetes plugin (a pod per build), or the Maven wrapper <code>./mvnw</code> with only a JDK present.</details>

17. How do Jenkins, Terraform and Ansible fit together in the course project?
<details><summary>Answer</summary>Jenkins orchestrates: it builds and tests the code, builds and pushes an image or artifact, runs Terraform to create or update infrastructure, and runs Ansible (or kubectl/Helm) to deploy and configure. Then it smoke-tests the health endpoint.</details>

18. Three things to keep a Jenkins server secure?
<details><summary>Answer</summary>Run LTS and apply Jenkins/plugin security updates; use authentication and authorization (matrix/RBAC/SSO) behind HTTPS; minimise plugins; keep secrets in the credentials store; restrict the script console; set controller executors to 0; back up <code>JENKINS_HOME</code>.</details>
