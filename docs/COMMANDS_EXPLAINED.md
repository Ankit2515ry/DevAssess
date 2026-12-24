# The running commands, word by word

[RUNNING_GUIDE.md](RUNNING_GUIDE.md) tells you **what to run**. This page explains **what each word means**, so you can read a command, change it, and write your own.

---

## 1. How any command is built

```
docker  compose  -f dev/compose.yml  up  -d  --wait
└─┬──┘  └──┬──┘  └───────┬───────┘  └┬┘ └┬┘ └──┬─┘
program  sub-     option + value    sub- options
         command                    command
```

- **Program:** the first word, the tool that runs (`docker`, `git`, `npm`, `ls`).
- **Subcommand:** an action of that tool (`docker compose`, `git clone`, `npm run`). Many big tools work like this, the way a C++ program checks `argv[1]` and picks a function.
- **Options (flags):** they change how the action works. They start with `-` or `--`:
  - `-d`: one dash, one letter, the short form.
  - `--detach`: two dashes, a whole word, the long form. It means the same as `-d`.
  - Some options take a value: `-f dev/compose.yml` means "the file is `dev/compose.yml`".
- **Arguments:** what the command works on, such as a file name or a URL.

Every word reaches the program as one entry of `argv`, exactly like `int main(int argc, char* argv[])` in C++. A program decides by itself what its words mean. That's why `-f` means "file" for `docker compose` but "follow" for `tail`.

**Help is always built in:** `docker compose up --help`, `git clone --help`, `man tail`. Press `q` to leave a `man` page.

---

## 2. Shell symbols you see everywhere

| Symbol | Meaning | Example |
|---|---|---|
| `~` | your home folder, `/home/ankit` | `cd ~/code` |
| `.` | the folder you are in | `./mvnw` runs `mvnw` from this folder |
| `..` | the folder above | `cd ..` |
| `/` at the start | a path from the top of the disk (absolute path) | `/mnt/c/Users` |
| no `/` at the start | a path from the folder you are in (relative path) | `dev/services.sh` |
| `#` | a comment: the shell ignores the rest of the line | `dev/ollama.sh stop   # if the tutor ran` |
| `&&` | run the second command **only if** the first worked | `cd frontend && npm run dev` |
| `\|` | a pipe: the output of the left command becomes the input of the right one | `grep -i error x.log \| tail -n 20` |
| `*` | a wildcard: every name that fits | `dev/*.sh` = every `.sh` file in `dev/` |
| `\` at the end of a line | the command continues on the next line | long `git add` commands |
| `<you>` (in this guide) | **not** typed as it is: put your own value there | `/mnt/c/Users/<you>/Downloads` → `/mnt/c/Users/ankit/Downloads` |
| `Ctrl+C` | stops the program running in this terminal | stops Vite or `tail -f` |
| `Tab` key | completes a file or folder name you started typing | `dev/ser` + `Tab` → `dev/services.sh` |
| `↑` key | shows your last commands again | no need to type them again |

**Exit code:** every command ends with a number. `0` means it worked; anything else means a failure. `&&` looks at this number. You can see it with `echo $?`.

---

## 3. Moving around and files

| Command | Word by word |
|---|---|
| `cd ~/code/DevAssess` | **c**hange **d**irectory: go into that folder. Most project commands only work from the project root. |
| `pwd` | **p**rint **w**orking **d**irectory: where am I? |
| `ls` | **l**i**s**t the files here. `ls -la` also shows hidden files (names that start with `.`, like `.env`) with details. |
| `mkdir -p ~/code` | **m**a**k**e **dir**ectory. `-p` = also make missing parent folders, and no error if it already exists. |
| `cp a b` | **c**o**p**y a to b. `cp -n` = **n**o overwrite: skip if b already exists. That's why the guide uses `cp -n dev/.env.example dev/.env`: it can never destroy your real `.env`. |
| `mv a b` | **m**o**v**e or rename a to b. |
| `unzip file.zip` | unpacks the ZIP into the folder you are in. |
| `chmod +x mvnw dev/*.sh` | **ch**ange **mod**e (permissions). `+x` = add the e**x**ecute permission, so the file may run as a program. Without it: `Permission denied`. |
| `cat file` | prints a whole file. |
| `tail -n 20 file` | prints the last 20 lines. |
| `tail -f dev/.run/edge-gateway.log` | `-f` = **f**ollow: keeps showing new lines as they are written. `Ctrl+C` stops the *reading*, not the service. |
| `grep -i error file` | prints only the lines that contain `error`. `-i` = **i**gnore case (`Error`, `ERROR` too). |
| `grep -i error x.log \| tail -n 20` | the error lines, then only the last 20 of them. |

---

## 4. Installing tools: `sudo apt install unzip`

| Word | Meaning |
|---|---|
| `sudo` | "**s**uper**u**ser **do**": run the next command as the administrator (root). It asks for your Ubuntu password. Use it only when a command must change the system. |
| `apt` | Ubuntu's package manager: it downloads and installs programs. |
| `install` | the subcommand: install a package. |
| `unzip` | the package name. |

---

## 5. Getting the code

### `git clone https://github.com/Ankit2515ry/DevAssess.git`
| Word | Meaning |
|---|---|
| `git` | the version-control program. |
| `clone` | make a full copy of a repository, with all its history, in a new folder (here `DevAssess`). |
| the URL | where the repository lives. |

### `git pull`
Downloads the new commits from GitHub and adds them to your copy. It must be run inside the project folder.

### Other git words you'll use
| Command | Meaning |
|---|---|
| `git status` | what changed since the last commit |
| `git diff` | the exact changed lines |
| `git log --oneline -5` | the last 5 commits, one line each |
| `git add <files>` | choose the files that go into the next commit |
| `git commit -m "message"` | save the chosen changes as one commit. `-m` = the **m**essage follows. |
| `git push` | send your commits to GitHub |

---

## 6. Docker (the infrastructure)

Docker runs programs in **containers**: small, separate Linux systems. One container is PostgreSQL, one is Kafka, and so on. An **image** is the template, like a class; a **container** is a running copy, like an object.

### `docker compose -f dev/compose.yml up -d --wait`
| Word | Meaning |
|---|---|
| `docker` | the Docker program. |
| `compose` | the tool that starts **many** containers together from one description file. |
| `-f dev/compose.yml` | **f**ile: which description file. Ours lists PostgreSQL, Valkey, Kafka, MongoDB, RustFS (S3) and Mailpit. Without `-f`, compose looks for `compose.yml` in the folder you are in. |
| `up` | create the containers if needed, and start them. |
| `-d` | **d**etached: run them in the background and give the terminal back. Without it, all their logs fill this terminal and `Ctrl+C` stops them. |
| `--wait` | don't return until every container reports *healthy*. So when the command ends, the databases are really ready. |

### `docker compose -f dev/compose.yml down`
`down` = stop the containers **and remove** them. The *data* survives, because it lives in **volumes** (storage kept outside the containers).

| Add this | Effect |
|---|---|
| `-v` | also delete the volumes = **all databases and files are gone**. Never, unless you mean it. |

### `docker compose -f dev/compose.yml stop`
Only stops the containers and keeps them. `up -d --wait` starts the same ones again.

### Other docker words
| Command | Meaning |
|---|---|
| `docker ps` | list the running containers (**p**rocess **s**tatus). `docker ps -a` = also stopped ones. |
| `docker compose -f dev/compose.yml ps` | only the containers of this compose file |
| `docker compose -f dev/compose.yml logs -f kafka` | the logs of one container. `-f` = follow. |
| `docker compose -f dev/compose.yml exec postgres psql -U postgres` | `exec` = run a command **inside** a running container: here `psql`, the PostgreSQL shell, as user (`-U`) `postgres`. Leave it with `\q`. |
| `docker compose -f dev/compose.observability.yml up -d` | the same idea with a second file: the monitoring tools (Grafana, Prometheus…). |

---

## 7. Building the backend: `./mvnw ...`

`mvnw` is the **Maven Wrapper**. Maven builds Java projects, like CMake plus make in C++: it downloads libraries, compiles, runs tests and makes the `.jar` files. The wrapper downloads exactly the Maven version this project needs, so `./mvnw` works the same everywhere. The `./` means "the `mvnw` in this folder" (the shell doesn't look in the current folder by itself).

### `./mvnw verify`
`verify` is a **phase**. Maven phases run in order, and asking for one runs all earlier ones:

```
compile → test → package → verify
(javac)  (unit    (make the   (integration tests,
          tests)   .jar)       Testcontainers)
```

So `verify` = compile + all tests + JARs. The full check; takes many minutes.

### `./mvnw -DskipTests package`
| Word | Meaning |
|---|---|
| `-DskipTests` | `-D` sets a setting (a "property"), like `g++ -DNAME` defines a macro. `skipTests` = don't run tests. |
| `package` | stop after making the JARs. |

Fast rebuild when you only want new JARs.

### `./mvnw -pl services/challenge-service -am -DskipTests package`
| Word | Meaning |
|---|---|
| `-pl services/challenge-service` | **p**roject **l**ist: build only this module, not all of the project's modules (there are about 25). |
| `-am` | **a**lso **m**ake: also build the modules it needs (our shared `platform/` libraries). |
| `-q` (if you see it) | **q**uiet: print only errors. |

After this, restart that one service so it uses the new JAR.

---

## 8. Our own scripts in `dev/`

These are bash files written for this project. `dev/services.sh` means "the file `services.sh` in the folder `dev`". You can read every one of them, for example with `cat dev/services.sh`. The pattern is always **script, action, and sometimes a name**:

```
dev/services.sh   start   tutor
└─────┬──────┘   └─┬─┘   └─┬─┘
   script        action   which one (optional)
```

### `dev/services.sh`: the Spring Boot services
| Command | What it does |
|---|---|
| `dev/services.sh start` | starts the 12 core services in the right order (first discovery and config, then the rest), each as `java -jar` in the background, then waits until each answers *healthy*. Logs go to `dev/.run/<name>.log`. |
| `dev/services.sh start tutor` | starts only the group `tutor` (= `ai-assistant-service`). Groups: `tutor`, `contests`, `review`, `second-node`. |
| `dev/services.sh start challenge-service` | starts one service by name. |
| `dev/services.sh status` | one line per service: `healthy`, `running, not healthy` or `stopped`. |
| `dev/services.sh stop` | stops everything it started, the optional ones first, politely (the service finishes open requests). |
| `dev/services.sh stop tutor` | stops only that group or service. |
| `PROFILE=local dev/services.sh start` | `NAME=value` before a command sets a variable **only for that one command**. Here it picks the lighter `local` mode. |
| `DEVASSESS_TIMED_LIMIT=3m dev/services.sh start assessment-service` | the same trick: this one start of assessment-service gets a 3-minute timer for testing. |

### Other scripts
| Command | What it does |
|---|---|
| `dev/ollama.sh start` / `stop` / `status` | the local AI model server for the tutor |
| `dev/ollama.sh ask "question"` | ask the model directly. The quotes keep the whole question as **one** argument; without them every word would be a separate argument. |
| `dev/challenge.sh images` | builds the Docker images the sandboxes use (Java, Python, Node) |
| `dev/challenge.sh publish all` | puts the 5 real challenges into the catalog |
| `dev/make-admin.sh` | lists users; `dev/make-admin.sh USER_ID` makes one an admin |
| `dev/api.sh login`, then `dev/api.sh GET /api/v1/me` | sign in once, then call the API as yourself. `GET` is the HTTP method, then the path. |

---

## 9. The web page: `npm`

`npm` is Node.js's package manager, the Maven of JavaScript.

| Command | Word by word |
|---|---|
| `npm --prefix frontend ci` | `--prefix frontend` = work in the `frontend` folder (without going there with `cd`). `ci` = **c**lean **i**nstall: install exactly the library versions written in `package-lock.json` into `node_modules/`. |
| `cd ~/code/DevAssess/frontend` then `npm run dev` | `run` = run a script named in `package.json`; `dev` is our script that starts **Vite**, the development web server on port 5173. It keeps running in this terminal until `Ctrl+C`. |
| `npm --prefix frontend test` | runs the frontend tests. |
| `npm --prefix frontend run build` | makes the final optimized web files. |

---

## 10. Looking at running programs (processes)

| Command | Word by word |
|---|---|
| `ss -ltnp` | **s**ocket **s**tatistics: who listens on which port. `-l` = **l**istening, `-t` = **T**CP, `-n` = show **n**umbers (`8080`, not names), `-p` = show the **p**rocess. |
| `pgrep -f challenge-service.jar` | **p**rocess **grep**: the process number (PID) of the program whose **f**ull command line contains that text. |
| `kill 12345` | asks process 12345 to stop politely (signal `TERM`): it can clean up first. |
| `kill -9 12345` | forces it to stop at once (signal `KILL`, number 9). Last resort: no cleanup. |
| `pkill -f vite` | `pgrep` and `kill` in one: stops every process whose command line contains `vite`. |

---

## 11. Windows side

| Command (in **PowerShell**, not Ubuntu) | Meaning |
|---|---|
| `wsl --shutdown` | stops the whole Ubuntu (WSL2) virtual machine and gives all its memory back to Windows. Next time you open Ubuntu it starts again. |
| `sudo service docker start` (in Ubuntu) | start Docker Engine if `docker ps` says it can't connect. `service` = manage a background system program; `docker` = which one; `start` = the action. |

---

## 12. Read a new command yourself

1. **The first word** is the program. Not sure what it is? `type <word>`.
2. **The next plain word** is often the action (`up`, `clone`, `start`).
3. **Words with `-`** change the behaviour: look them up in `<program> --help`.
4. **The rest** is what it works on: files, names, URLs.
5. **`&&`, `|`, `#`** join or end commands (Section 2).

Try it on: `docker compose -f dev/compose.yml logs -f kafka`. Program `docker`, tool `compose`, file `dev/compose.yml`, action `logs`, `-f` follow, container `kafka`: *show and keep showing Kafka's log*.
