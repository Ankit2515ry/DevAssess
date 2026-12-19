# Linux

- **Video:** [starts at 55:34:32](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=200072s)
- **Lecturer's material:** this part has no code repo. The lecturer's written notes for the same Linux lessons are in [navinreddy20/devops-notes](https://github.com/navinreddy20/devops-notes) (`markdown_notes/04`–`12`). They cover:
  - OS and file system;
  - file commands, `vi`, `sed`;
  - users, groups and sudo;
  - SSH and permissions;
  - `find`, `zip`, networking, `awk`, links, packages;
  - `httpd`, `systemctl`, `scp`, architecture;
  - shell scripting 1 & 2;
  - cron.

  These notes follow that material, fix its mistakes (§28), and add what a Java developer needs to run a Spring Boot app on Linux (§27).
- **How it was tested:** this machine is Windows 11 without WSL or Docker. Every command marked **(real)** was run in Git Bash, which uses the **same GNU programs** as Linux: bash 5.3, grep 3.0, sed 4.9, gawk 5.4, findutils 4.11, tar 1.35, OpenSSH 10.5.
  - Commands that need a real Linux kernel or root are marked **(expected)**: users, `chmod` semantics, `systemctl`, `apt`/`dnf`, soft links, cron.
  - Git Bash differences found during testing are noted where they matter.

---

## 1. What an operating system is

An **operating system (OS)** sits between programs/users and the hardware. It:
- manages the CPU (scheduling processes), memory, disks (file systems) and devices;
- gives programs a safe interface to all of these (**system calls**);
- gives users a way to talk to the machine: a GUI or a **CLI** (command line).

Major OSs: Linux, Windows, macOS, Android (Linux kernel), iOS.

**Why servers run Linux:**
- free and open source, no licence cost per server;
- stable, scriptable, and runs headless (no GUI needed, so less memory and attack surface);
- the reference platform for Docker, Kubernetes, Jenkins, Nexus, SonarQube, web servers and most cloud VMs.

The lecturer's slide says Windows is "single-user, lower security, paid"; take that with care:
- Windows (especially Windows Server) is multi-user and can be secured well.
- The real reasons Linux dominates servers are cost, automation via the CLI, the ecosystem, and its tradition as a Unix-like server OS.

---

## 2. A short history, and kernel vs distribution

| Year | Event |
|---|---|
| 1969 | **Unix** at Bell Labs (Ken Thompson, Dennis Ritchie), rewritten in C in 1973 |
| 1983 | **GNU** project (Richard Stallman): free Unix-like tools (bash, gcc, coreutils, grep, sed…) |
| 1987 | **Minix** (Andrew Tanenbaum), a small Unix-like teaching OS with a restrictive licence |
| 1991 | **Linus Torvalds**, a Finnish student, announces a free kernel for his 386 PC, inspired by Minix |
| 1992 | Linux relicensed under the **GPL** |

- **Linux** strictly means the **kernel**.
- A **distribution (distro)** = kernel + GNU tools + package manager + installer + defaults. There are hundreds of distros.
- That's why the commands in these notes (GNU `grep`, `sed`, `bash`) also work in Git Bash on Windows: they're the same GNU programs, just without the Linux kernel.

| Family | Distros | Package format / manager |
|---|---|---|
| Red Hat | **RHEL**, Fedora, CentOS Stream, Rocky, AlmaLinux, **Amazon Linux** | `.rpm` / **`dnf`** (`yum` is an alias on RHEL 8+ and Amazon Linux 2023) |
| Debian | Debian, **Ubuntu**, Kali (security testing), Linux Mint | `.deb` / **`apt`** |
| SUSE | SLES, openSUSE | `.rpm` / `zypper` |
| Others | **Alpine** (tiny, common in Docker images), Arch | `apk`, `pacman` |

---

## 3. Linux architecture

```
   [ Applications ]   java, nginx, your Spring Boot jar, ls, vi …
          │
   [    Shell     ]   bash/sh/zsh: reads your command, finds the program, starts it
          │           (system calls: open, read, write, fork, execve, kill …)
   [    Kernel    ]   processes, memory, file systems, drivers, network stack, permissions
          │
   [   Hardware   ]   CPU, RAM, disk, NIC
```
- The **shell** is just a program. It parses a command line such as `ls -l | grep txt`, then asks the kernel to create processes, connect their input and output, and run them.
- The **kernel** is the only part that touches hardware directly.

**C++ analogy:**
- When your C++ program calls `printf`, libc eventually calls the `write()` system call, and the kernel puts bytes on the terminal.
- The shell starting `ls` is `fork()` + `execve("/usr/bin/ls", …)`.

---

## 4. Getting a Linux machine

| Option | How | Good for |
|---|---|---|
| **Cloud VM** (lecturer: AWS EC2) | launch an instance (Amazon Linux / Ubuntu), download the key pair `.pem`, connect with SSH | real servers, the DevOps parts that follow |
| **WSL 2** on Windows | `wsl --install` (admin PowerShell), then e.g. Ubuntu from the Store | daily practice on a Windows laptop |
| VirtualBox / VMware / Hyper-V | install an ISO | full desktop Linux |
| Docker container | `docker run -it ubuntu bash` | throw-away practice shell |
| Git Bash (this machine) | comes with Git for Windows | GNU commands only: no Linux kernel, users, systemd or real permissions |

**Free tier:** the lecture mentions "750 free hours" of EC2. AWS changed its free tier for new accounts in 2025 (credit-based), so check the current terms and **stop or terminate instances** you aren't using.

**Connecting to EC2:**

Linux/macOS:
```bash
chmod 400 mykey.pem                        # ssh refuses keys readable by others
ssh -i mykey.pem ec2-user@<public-ip>      # Amazon Linux user; Ubuntu AMIs use "ubuntu"
```
Command Prompt (Windows 10/11 ship OpenSSH):
```bat
icacls mykey.pem /inheritance:r /grant:r "%USERNAME%:R"
ssh -i mykey.pem ec2-user@<public-ip>
```
PowerShell:
```powershell
icacls .\mykey.pem /inheritance:r /grant:r "$($env:USERNAME):(R)"
ssh -i .\mykey.pem ec2-user@<public-ip>
```
- `icacls` is the Windows equivalent of `chmod 400`. Without it, Windows OpenSSH stops with `WARNING: UNPROTECTED PRIVATE KEY FILE!`.
- The lecturer uses **MobaXterm**, a Windows SSH client with a file browser. PuTTY or the built-in `ssh` work too.

---

## 5. The file system

"**Everything is a file**": regular files, directories, devices (`/dev/sda`), even process info (`/proc/<pid>/status`).

The first character of `ls -l` shows the type:

| Char | Type | Example |
|---|---|---|
| `-` | regular file | `-rw-r--r-- … notes.txt` |
| `d` | directory | `drwxr-xr-x … devops` |
| `l` | symbolic (soft) link | `lrwxrwxrwx … soft.txt -> ft.txt` |
| `c` / `b` | character / block device | `/dev/tty`, `/dev/sda` |
| `s` / `p` | socket / named pipe | `/run/docker.sock` |

**One tree, starting at `/`.** There are no drive letters; disks are *mounted* into the tree.

| Path | Contains |
|---|---|
| `/` | root of everything |
| `/home/<user>` | users' home directories (`~`) |
| `/root` | home of the `root` user |
| `/etc` | **configuration** (`/etc/passwd`, `/etc/ssh/sshd_config`, `/etc/sudoers`) |
| `/var` | variable data: **`/var/log`** (logs), `/var/www/html` (web root), `/var/lib` |
| `/tmp` | temporary files (often cleared on reboot) |
| `/usr/bin`, `/bin` | programs (`/bin` is usually a link to `/usr/bin` today) |
| `/sbin`, `/usr/sbin` | admin programs |
| `/opt` | optional/third-party software (e.g. `/opt/myapp`) |
| `/proc`, `/sys` | kernel and process info as virtual files |
| `/dev` | devices |
| `/mnt`, `/media` | mount points |

**Paths:**
- **Absolute** paths start at `/`: `/home/ankit/devops`.
- **Relative** paths start from the current directory: `devops/notes`, `../other`.
- Shortcuts: `.` (here), `..` (parent), `~` (home), `-` in `cd -` (previous directory).
- Names are **case-sensitive**: `Notes.txt` ≠ `notes.txt`.

---

## 6. Navigating and managing directories (real)

```bash
pwd                      # print working directory
cd devops   cd ..   cd ~   cd /var/log   cd -
mkdir devops             # create
mkdir -p a/b/c           # create the whole chain
rmdir devops             # delete an EMPTY directory
rm -r a                  # delete a directory and everything in it
```
Real:
```
$ rmdir a
rmdir: failed to remove 'a': Directory not empty
$ rm -r a && echo removed-a
removed-a
```
**`ls` options** (real; files created in the order telusko, alien, then zeta 1 s later):

| Command | Meaning | Order seen |
|---|---|---|
| `ls` | names, alphabetical | alien.txt devops telusko.txt zeta.txt |
| `ls -l` | **long format** (type, permissions, links, owner, group, size, date) | still alphabetical |
| `ls -lr` | long, **reverse** order | zeta.txt telusko.txt devops alien.txt |
| `ls -lt` | newest first | zeta.txt alien.txt telusko.txt devops |
| `ls -ltr` | **oldest first** (handy: newest at the bottom, next to your prompt) | devops telusko.txt alien.txt zeta.txt |
| `ls -a` | include hidden files (names starting with `.`) | . .. alien.txt … |
| `ls -lh` | human-readable sizes (K, M, G) | |
| `ls -s` | size in **blocks** before each name | `0 alien.txt` … |
| `ls -li` | include inode numbers (§14) | |
| `ls -ld dir` | the directory itself, not its content | |

The lecturer's notes say `ls -l` lists "in alphabetical order" and `ls -s` shows "soft links". In fact `-l` means *long format* (alphabetical is the default anyway), and `-s` shows *sizes*.

---

## 7. Working with files (real)

```bash
touch telusko.txt alien.txt     # create empty files (or update the timestamp)
cat > f1.txt                    # type text, end with Ctrl+D  (OVERWRITES)
cat >> f1.txt                   # append
cat f1.txt    cat -n f1.txt     # show / with line numbers
tac f1.txt                      # lines in reverse order (last line first)
rev f1.txt                      # reverse the CHARACTERS of each line
head f1.txt   head -n 2 f1.txt  # first 10 / first 2 lines
tail f1.txt   tail -n 2 f1.txt  # last 10 / last 2 lines
tail -f app.log                 # FOLLOW a growing log (Ctrl+C to stop)
less big.log                    # page through (space, b, /search, q)
cp f1.txt f2.txt                # copy  (cp -r dir1 dir2 for directories)
mv old.txt new.txt              # rename
mv f1.txt devops/               # move
rm f1.txt                       # delete (no recycle bin!)
rm -rf dir                      # delete recursively, no questions: double-check the path
wc f1.txt                       # lines words bytes
diff f1.txt f2.txt              # differences
history                         # previous commands (!123 reruns number 123, Ctrl+R searches)
```
Real output with a 6-line `f1.txt`:
```
$ cat -n f1.txt
     1  I am learning aws
     2  DevOps with AWS and Linux
     3  python is also useful
     4  aws ec2 runs linux
     5  java java java
     6  hello hello hello
$ tac f1.txt | head -2
hello hello hello
java java java
$ wc f1.txt
  6  23 118 f1.txt                  ← lines, words, bytes
$ diff f1.txt f2.txt                 (f2 has "handy" instead of "useful")
3c3
< python is also useful
---
> python is also handy
$ cat f1.txt f2.txt > f3.txt; wc -l f3.txt
12 f3.txt
```
- `rev` isn't in Git Bash (it comes from util-linux on Linux). On Linux, `rev f1.txt` prints `swa gninrael ma I` for line 1: it reverses **characters**, not words.
- `diff` exit codes: 0 = same, 1 = different, 2 = error. Scripts use these.
- For Java developers, **`tail -f`** on application logs is probably the command you'll use most on a server. `tail -F` keeps following across log rotation.

---

## 8. The `vi` / `vim` editor

Servers rarely have a GUI editor; `vi` is always there. It's a **modal** editor:

```
             i, a, o                    :
 Normal  ──────────────►  Insert      Normal ─────► Command-line (:w, :q …)
 (command) ◄──────────── (typing)       ▲              │
                 Esc                    └── Enter/Esc ─┘
```
The lecturer calls the `:` mode "ESC mode"; its usual name is **command-line (Ex) mode**.

| Keys (Normal mode) | Action |
|---|---|
| `i` / `a` / `o` | insert before cursor / after cursor / on a new line below |
| `Esc` | back to Normal mode |
| `h j k l` (or arrows) | move left, down, up, right |
| `gg` / `G` / `:15` | go to first line / last line / line 15 |
| `x` / `dd` / `5dd` | delete character / line / 5 lines |
| `yy` / `p` | copy (yank) line / paste |
| `u` / `Ctrl+R` | undo / redo |
| `/text` then `n` | search forward, next match |
| `:%s/old/new/g` | replace in the whole file (same syntax as `sed`) |
| `:set number` | show line numbers |
| `:w` / `:q` / `:wq` (or `:x`, `ZZ`) / `:q!` | save / quit / save and quit / quit **without** saving |

To leave vi when stuck: press `Esc`, type `:q!`, then Enter.

`nano` is the beginner-friendly alternative: shortcuts are shown at the bottom, Ctrl+O saves, Ctrl+X exits.

---

## 9. `grep`: search text (real)

```
$ grep 'aws' f1.txt              → I am learning aws / aws ec2 runs linux
$ grep -i 'AWS' f1.txt           → also "DevOps with AWS and Linux"   (ignore case)
$ grep -n aws f1.txt             → 1:I am learning aws / 4:aws ec2 runs linux
$ grep -v aws f1.txt             → lines NOT containing aws
$ grep -vc aws f1.txt            → 4
$ grep -c java f1.txt            → 1      ← counts LINES, the line has "java" 3 times
$ grep -o java f1.txt | wc -l    → 3      ← count occurrences
$ grep aws *                     → f1.txt:I am learning aws …   (filename prefix with several files)
$ grep -rl linux .               → ./f1.txt ./f2.txt ./f3.txt   (-r recursive, -l only names)
$ grep -w ec2 f1.txt             → whole words only
$ grep -E '^(aws|java)' f1.txt   → aws ec2 runs linux / java java java   (extended regex)
$ grep zzz f1.txt; echo $?       → 1      (exit 0 = found, 1 = not found, 2 = error)
```
Useful extras:
- `-A 3` / `-B 3` / `-C 3`: lines after/before/around each match. Great for stack traces: `grep -A 20 Exception app.log`.
- `-h`: hide filenames.
- `--color`: highlight matches.

**Regex basics:**
- `^` start of line, `$` end of line;
- `.` any character, `*` zero or more, `+` one or more (with `-E`);
- `[0-9]` a class, `\b` a word boundary.

---

## 10. `sed`: the stream editor (real)

`sed` edits text **line by line** as it streams through. By default it prints the result and does **not** change the file; `-i` edits **in place**.

```
$ echo "hello hello hello" | sed 's/hello/hi/'     → hi hello hello      (first per line)
$ echo "hello hello hello" | sed 's/hello/hi/2'    → hello hi hello      (2nd occurrence)
$ echo "hello hello hello" | sed 's/hello/hi/g'    → hi hi hi            (all)
$ echo "hello hello hello" | sed 's/hello/hi/2g'   → hello hi hi         (2nd onwards)
```
With `n.txt` = "line 1" … "line 8":
```
$ sed '3d' n.txt      → line 1,line 2,line 4,…,line 8         delete line 3
$ sed '$d' n.txt      → line 1 … line 7                       delete the last line
$ sed '3,6d' n.txt    → line 1,line 2,line 7,line 8           delete lines 3–6
$ sed 'n,5d' n.txt    → sed: -e expression #1, char 2: extra characters after command
                         (the lecture's "nth to 5th" means a NUMBER: sed '2,5d')
$ sed -n '2,4p' n.txt → line 2,line 3,line 4                  print a range only
$ sed '3i INSERTED' n.txt   → … line 2 / INSERTED / line 3 …   insert before line 3
$ sed '$a APPENDED' n.txt   → … line 8 / APPENDED              append after the last line
$ sed -n '/python/p' f1.txt → python is also useful            print matching lines
$ sed '/python/p' f1.txt | grep -c python  → 2   ← without -n the line prints twice
$ sed '/python/d' f1.txt | wc -l           → 5   delete matching lines
$ sed -i.bak 's/line/LINE/' m.txt          → m.txt changed, m.txt.bak = original
$ echo /usr/local/bin | sed 's#/usr/local#/opt#'  → /opt/bin   (any delimiter avoids escaping /)
```
**DevOps use:** edit config files in scripts without opening an editor.
```bash
sudo sed -i 's/^#\?PasswordAuthentication.*/PasswordAuthentication yes/' /etc/ssh/sshd_config   # (expected)
sed -i 's/server.port=8080/server.port=9090/' application.properties
```
**Caution with `-i`:**
- It overwrites the file. Test without `-i` first, or use `-i.bak`.
- On macOS (BSD sed) the syntax is `sed -i '' …`.

---

## 11. `awk`: columns and small reports (real)

`awk 'pattern { action }' file`. It splits each line into fields `$1, $2, …` (default separator: whitespace). `$0` is the whole line, `NR` the line number, `NF` the number of fields.

With `employee.txt`:
```
ravi developer IT 50000
sita manager HR 70000
anil manager IT 90000
meena tester IT 40000
```
```
$ awk '{print $1}' employee.txt                   → ravi sita anil meena
$ awk '{print $1,$4}' employee.txt                → ravi 50000 / sita 70000 …
$ awk '/manager/ {print $1}' employee.txt         → sita anil
$ awk '$4 > 45000 {print NR": "$1}' employee.txt  → 1: ravi 2: sita 3: anil
$ awk '{s+=$4} END {print "total", s, "avg", s/NR}' employee.txt   → total 250000 avg 62500
$ awk '{c[$3]++} END {for (d in c) print d, c[d]}' employee.txt     → HR 1 / IT 3
$ echo "a,b,c" | awk -F, '{print $2}'             → b        (-F sets the separator)
```
Real-life one-liners:
```bash
ps aux | awk '$3 > 50 {print $2, $11}'       # PID and command of processes using >50% CPU
df -h | awk 'NR>1 {print $5, $6}'            # usage % per mount
awk '{print $1}' access.log | sort | uniq -c | sort -nr | head   # top client IPs
```

---

## 12. Pipes and redirection (real)

Every process has three standard streams:

| fd | Name | Default |
|---|---|---|
| 0 | stdin | keyboard |
| 1 | stdout | terminal |
| 2 | stderr | terminal |

```
$ date > t.txt; date >> t.txt; wc -l < t.txt        → 2     (> overwrite, >> append, < input)
$ ls t.txt nosuch > out.log 2> err.log; echo $?     → 2
  out.log: t.txt
  err.log: ls: cannot access 'nosuch': No such file or directory
$ ls t.txt nosuch &> both.log                       → both streams in one file
$ ls t.txt nosuch > both2.log 2>&1                  → identical (the portable spelling)
$ mkdir alien &> error.log; cat error.log           → mkdir: cannot create directory 'alien': File exists
$ printf 'b\na\nb\nc\nb\n' | sort | uniq -c | sort -nr | tee counts.txt | head -1   →  3 b
$ ls nosuch 2>/dev/null; echo $?                    → 2   (error hidden; /dev/null discards)
$ mkdir alien 2>/dev/null && echo created || echo "already exists"   → already exists
```
- The lecture's table says `&>` "redirects error messages". It redirects **both** stdout and stderr. Use `2>` for errors only.
- `&>` is bash syntax. In `sh`/dash (Ubuntu's `/bin/sh`), `cmd &> file` means "run `cmd` in the background, then truncate `file`". Use `> file 2>&1` in portable scripts.
- **Order matters:** `> file 2>&1` sends both to the file, but `2>&1 > file` sends stderr to the terminal.
- `|` (pipe) connects the stdout of one command to the stdin of the next.
- `tee` writes to a file **and** passes the data on.
- Chaining commands:
  - `a && b`: run b only if a succeeded (exit 0).
  - `a || b`: run b only if a failed.
  - `a ; b`: always run both.

**C++ analogy:**
- `>` is like reopening fd 1 onto a file (`dup2(fd, 1)`).
- A pipe is `pipe()` + `fork()`: stdout of one process becomes stdin of the next.
- stderr is `std::cerr`.

---

## 13. `find` and `locate` (real)

```
$ find home -name demo.txt              → home/u1/demo.txt  home/u2/demo.txt
$ find home -type f -empty              → home/u2/demo.txt  home/u2/empty.log
$ find home -type d -empty              → home/u2/emptydir
$ find . -iname 'DEMO*'                 → case-insensitive name
$ find . -maxdepth 1 -name '*.txt' -size -1k
$ find home -mmin +60                   → modified MORE than 60 minutes ago
$ find home -mtime 30                   → home/u1/exactly30.txt   ← only "30 days old" (30–31 days)
$ find home -mtime +30                  → home/u1/ancient.txt     ← older than 30 days
$ find home -name '*.txt' -exec wc -c {} +     → run a command on the results
$ find /var/log -name '*.log' -mtime +7 -delete   (expected) clean old logs
```
- The lecturer's "Delete 30 days old files: `find /home -mtime 30 -delete`" only deletes files that are exactly 30 days old. For "older than 30 days" use **`-mtime +30`**. The real test proved the difference.
- **Always run `find … -print` (or without `-delete`) first** and check the list.
- `-mtime n` counts 24-hour periods; `-mmin` counts minutes; `+n` = more than, `-n` = less than.

**`locate name`** is much faster: it searches a prebuilt database instead of walking the disk.
- Install with `sudo dnf install plocate` / `sudo apt install plocate`; older systems use `mlocate`.
- Refresh the database with `sudo updatedb`. Files created after the last update aren't found.

---

## 14. Hard and soft links

```bash
ln  ft.txt ft1.txt          # HARD link
ln -s ft.txt soft.txt       # SOFT (symbolic) link
ls -li                      # -i shows inode numbers
```
**Hard link (real):**
```
$ ls -li ft.txt ft1.txt
24488322975024732 -rw-r--r-- 2 … ft.txt      ← same inode, link count 2
24488322975024732 -rw-r--r-- 2 … ft1.txt
$ echo more >> ft.txt; cat ft1.txt     → original data / more
$ rm ft.txt; ls -l ft1.txt             → -rw-r--r-- 1 … ft1.txt   (count back to 1)
$ cat ft1.txt                          → original data / more     (data survives)
```
- A file's data lives in an **inode**; a *name* is just a directory entry pointing to it.
- A hard link is a second name for the same inode. The data is freed only when the **last** name is removed.
- Hard links can't cross file systems and can't point to directories.

**Soft link (expected on Linux).** Git Bash refused here with `Operation not permitted`, because native Windows symlinks need Developer Mode.
```
$ ln -s ft.txt soft.txt; ls -li
… 1234 -rw-r--r-- 1 … ft.txt
… 5678 lrwxrwxrwx 1 … soft.txt -> ft.txt     ← different inode, stores the PATH "ft.txt"
$ rm ft.txt; ls -l soft.txt
lrwxrwxrwx 1 … soft.txt -> ft.txt            ← the link is still there, now DANGLING
$ cat soft.txt
cat: soft.txt: No such file or directory
$ echo new > ft.txt; cat soft.txt            → new   (works again: it just follows the path)
```
The lecturer's note says "if we delete the original, the shortcut link file will also be deleted". It isn't deleted; it is left **dangling** (broken).

Soft links are everywhere:
- `/bin → usr/bin`;
- `java` → `/etc/alternatives/java` → the real JDK;
- `current → app-1.4.2` for zero-downtime deployments (switch the link, restart).

---

## 15. Archives: `tar`, `gzip`, `zip` (real)

```
$ tar -czvf proj.tar.gz proj      # c=create z=gzip v=verbose f=file
proj/
proj/README.md
proj/src/
proj/src/A.java
$ tar -tzf proj.tar.gz            # t = list contents
$ tar -xzf proj.tar.gz -C out     # x = extract, -C = into directory
$ ls -l proj.tar.gz               → 215 bytes
```
Other compression flags: `-j` (bzip2, `.tar.bz2`) and `-J` (xz, `.tar.xz`); plain `gzip file` / `gunzip file.gz`.

`zip` (the lecturer's commands; `zip` isn't in Git Bash, so expected):
```bash
zip telusko.zip *.txt         # create (the lecture's "zip telusko *.txt" adds .zip automatically)
zip -sf telusko.zip           # show files in the archive
zip telusko.zip alien4.txt    # add a file  (-r is for adding DIRECTORIES recursively)
zip -d telusko.zip alien4.txt # delete from the archive
zip -e secret.zip *.txt       # password-protected (classic ZipCrypto is weak; use for convenience only)
unzip telusko.zip             # extract   (unzip -l lists)
```
A Spring Boot `.jar` **is** a zip file: `unzip -l app.jar | head` lists `BOOT-INF/…`.

---

## 16. Users and groups (expected)

Linux is **multi-user**: every process runs as some user, and every file has an owner and a group.

| File | Holds (format) |
|---|---|
| `/etc/passwd` | `name:x:UID:GID:comment:home:shell`, e.g. `harsh:x:1001:1001::/home/harsh:/bin/bash` |
| `/etc/shadow` | password **hashes** (root-only) |
| `/etc/group` | `group:x:GID:member1,member2` |

UID 0 is **root** (superuser). System users have low UIDs; humans usually start at 1000.

```bash
sudo useradd harsh             # create (RHEL/Amazon Linux create /home/harsh; on Ubuntu add -m!)
sudo useradd -m -s /bin/bash harsh   # portable: make home, set shell
sudo adduser harsh             # Debian/Ubuntu interactive helper (home, password, prompts)
sudo passwd harsh              # set password
id harsh                       # uid=1001(harsh) gid=1001(harsh) groups=1001(harsh)
whoami                         # current user
sudo su - harsh                # become harsh (the "-" loads harsh's login environment)
exit                           # back
sudo usermod -l newname harsh  # rename (home dir NOT renamed; add -d /home/newname -m)
sudo userdel harsh             # delete user, keep home
sudo userdel -r harsh          # delete user AND home directory

cat /etc/group                 # list groups      (getent group devops: one group)
sudo groupadd devops
sudo usermod -aG devops harsh  # ADD to a supplementary group (-a is essential: without it, -G REPLACES all groups)
sudo gpasswd -d harsh devops   # remove from group
sudo groupmod -n ops devops    # rename group
sudo groupdel ops
```
- The lecture's `sudo lid -g devops` (list members) exists on RHEL-family systems (libuser). On Ubuntu use `getent group devops`.
- Group changes apply at the **next login** (or `newgrp devops`). This is the classic reason `docker` commands still say "permission denied" right after `usermod -aG docker $USER`.

**`sudo` and the sudoers file:**
- `sudo cmd` runs one command as root and is logged.
- `su` switches user. `sudo -i` / `sudo su -` gives a root shell; use it sparingly.
- Who may use sudo is defined in `/etc/sudoers`. **Edit it only with `sudo visudo`**: it checks the syntax before saving, and a broken sudoers file can lock you out of root.

```
harsh   ALL=(ALL:ALL) ALL          # user harsh: any host, as any user:group, any command
%wheel  ALL=(ALL)     ALL          # members of group wheel (RHEL); Ubuntu uses %sudo
deploy  ALL=(root) NOPASSWD: /usr/bin/systemctl restart myapp   # least privilege
```
**Better:** instead of editing the main file, add the user to the admin group (`usermod -aG wheel harsh` / `sudo`), or put a drop-in file in `/etc/sudoers.d/`.

---

## 17. File permissions

```
-rwxr-xr--  1 harsh devops 1204 Dec 19 10:14 deploy.sh
│└┬┘└┬┘└┬┘     owner group
│ u  g  o
type
```

| | File | Directory |
|---|---|---|
| `r` (4) | read content | list names (`ls`) |
| `w` (2) | modify content | create/delete/rename entries **inside** |
| `x` (1) | run as program | enter it (`cd`) and access entries |

Numeric form: add the values per class.

| Number | Bits | Typical use |
|---|---|---|
| 7 = 4+2+1 | rwx | |
| 6 = 4+2 | rw- | |
| 5 = 4+1 | r-x | |
| 4 | r-- | |
| **644** | rw-r--r-- | normal files |
| **755** | rwxr-xr-x | directories, scripts |
| **600 / 400** | rw------- / r-------- | private keys (`.pem`, `~/.ssh/id_ed25519`) |
| **777** | rwxrwxrwx | almost never: anyone can modify, a security hole |

```bash
chmod u+x deploy.sh        # add execute for owner
chmod g+w file             # add write for group
chmod o-r file             # remove read for others
chmod o=r file             # set others to exactly r
chmod a+r file             # all (u,g,o)
chmod 640 file             # rw-r-----
chmod -R 755 dir           # recursive
sudo chown harsh file              # change owner
sudo chown :devops file            # change group (or chgrp devops file)
sudo chown -R harsh:devops /opt/app   # both, recursive
```
- **`chmod`** changes *what* can be done; **`chown`** changes *who* owns the file.
- **Where 644 and 755 come from: `umask`.** New files start from 666 and directories from 777, and the umask bits are removed. This shell's real umask is `0022` (`u=rwx,g=rx,o=rx`): 666−022 = **644**, 777−022 = **755**.
- **Special bits:**
  - **setuid** (`4xxx`, e.g. `/usr/bin/passwd` runs as root);
  - **setgid** (`2xxx`; on a directory, new files inherit its group);
  - **sticky** (`1xxx`, `/tmp` is `drwxrwxrwt`: anyone can create, only the owner can delete).

**Git Bash vs Linux (real):** NTFS has no Unix permission bits, so Git Bash fakes them.
- `chmod 400 p.sh` showed `-r--r--r--` (only the read-only attribute was set).
- `chmod 777` changed nothing visible (`-rw-r--r--`).
- `./p.sh` ran **without** an execute bit, and a file starting with `#!` shows `x` automatically.

On real Linux, `./p.sh` without `x` fails with `Permission denied`. Practise permissions on a real Linux box.

---

## 18. SSH, keys and copying files

**Key-based login** (default on EC2):
- The server keeps your **public** key in `~/.ssh/authorized_keys`.
- You keep the **private** key (`.pem` / `id_ed25519`), mode 600/400.

Generate your own pair (real):
```
$ ssh-keygen -t ed25519 -f demo_key -N "" -C "demo@laptop"
$ ls demo_key*                → demo_key  demo_key.pub
$ head -1 demo_key            → -----BEGIN OPENSSH PRIVATE KEY-----     (never share)
$ cut -c1-40 demo_key.pub     → ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIJLB…   (safe to share)
$ ssh-keygen -lf demo_key.pub → 256 SHA256:Lk3f… demo@laptop (ED25519)
```
- Install it on a server with `ssh-copy-id -i demo_key.pub user@host`, or append the `.pub` line to `~/.ssh/authorized_keys`.
- `~/.ssh/config` saves typing:
  ```
  Host myec2
      HostName 203.0.113.10
      User ec2-user
      IdentityFile ~/.ssh/mykey.pem
  ```
  Then simply `ssh myec2`. `ssh -G host` prints the resolved settings (real: `user ec2-user`, `port 22`, `identityfile demo_key`).

**Copying files:**
```bash
scp -i mykey.pem app.jar ec2-user@<ip>:/home/ec2-user/       # local → server
scp -i mykey.pem ec2-user@<ip>:/var/log/app.log .            # server → local
scp -r -i mykey.pem dist/ ec2-user@<ip>:~/site/              # directory
rsync -avz -e "ssh -i mykey.pem" build/ ec2-user@<ip>:~/app/ # only changed files (needs rsync on both ends)
```
The lecture runs `sudo scp …`. `sudo` isn't needed unless you're reading a root-only file, and it can produce root-owned files.

**The lecturer's "enable password login" steps** (expected):
```bash
sudo vi /etc/ssh/sshd_config          # PasswordAuthentication yes
sudo sshd -t                          # test the config BEFORE restarting (no output = OK)
sudo systemctl restart sshd           # Ubuntu: the unit is "ssh" (sshd is an alias on most versions)
```
- **Drop-in files can override it.** Cloud images often put `PasswordAuthentication no` in `/etc/ssh/sshd_config.d/*.conf` (e.g. `60-cloudimg-settings.conf` on Ubuntu). If the change "doesn't work", check there: `sudo sshd -T | grep -i passwordauth` prints the *effective* value.
- **Security:** password login on an internet-facing server gets constant brute-force attempts. Prefer keys for every user: create `~harsh/.ssh/authorized_keys` with mode 600, owned by harsh. If you enable passwords, use strong ones plus fail2ban, and restrict port 22 in the security group to your IP.
- **Keep your current session open** while changing SSH settings. Test with a second terminal so a mistake doesn't lock you out.

---

## 19. Package managers (expected)

| Task | Debian/Ubuntu | RHEL / Amazon Linux 2023 / Fedora |
|---|---|---|
| refresh index | `sudo apt update` | (automatic) `sudo dnf makecache` |
| upgrade all | `sudo apt upgrade` | `sudo dnf upgrade` |
| install | `sudo apt install git` | `sudo dnf install git` (`yum` = alias) |
| remove | `sudo apt remove git` | `sudo dnf remove git` |
| search | `apt search tree` | `dnf search tree` |
| what's installed | `apt list --installed` | `dnf list installed` |
| low level | `dpkg -i x.deb` | `rpm -ivh x.rpm` |

**Installing Java** (pick a current LTS such as 21 or 25, not the lecture's 11):
```bash
sudo apt install openjdk-21-jdk                 # Ubuntu
sudo dnf install java-21-amazon-corretto-devel  # Amazon Linux 2023 (Corretto = Amazon's OpenJDK build)
java -version; javac -version
sudo update-alternatives --config java          # Debian/Ubuntu: choose between installed JDKs
```
- `snap install tree` (Ubuntu's Snap store) is an alternative to `apt` for some apps.
- On Ubuntu, always run `apt update` before `install`, otherwise you get "Unable to locate package".

---

## 20. Processes, services and system health

```bash
ps aux                      # all processes (user, PID, %CPU, %MEM, command)
ps -ef | grep java          # find the Java process   (pgrep -a java is cleaner)
jps -l                      # JDK tool: Java processes with their main class/jar
top                         # live view (q quits, P sort by CPU, M by memory); htop is nicer
free -h                     # memory: total/used/free/available
df -h                       # disk usage per file system
du -sh /var/log/*           # size of each item
uptime                      # time since boot + load average (1, 5, 15 min)
kill PID                    # SIGTERM (15): ask nicely
kill -9 PID                 # SIGKILL: force, no cleanup
pkill -f app.jar            # kill by command-line pattern
```
**Signals, tested for real with a bash "service" that traps SIGTERM:**
```bash
trap 'echo "got SIGTERM: cleaning up"; exit 0' TERM
while true; do sleep 1; done
```
```
kill <pid1>     → log: "got SIGTERM: cleaning up"   exit status 0
kill -9 <pid2>  → "Killed", no cleanup message       exit status 137 (= 128 + 9)
```
- **Always try `kill` (SIGTERM) first.** A Spring Boot app handles SIGTERM with a **graceful shutdown**: it finishes in-flight requests (`server.shutdown=graceful`), closes DB pools, and **deregisters from Eureka**.
- `kill -9` skips all of that. That is exactly why the killed instance in part 26 stayed in Eureka.
- A JVM stopped by SIGTERM exits with **143** (128 + 15).

**Background jobs (real):**
```
$ bash svc.sh > svc1.log 2>&1 &      # & = run in background, $! = its PID
$ jobs
[1]-  Running   bash svc.sh > svc1.log 2>&1 &
```
- `fg %1` / `bg %1` / Ctrl+Z (suspend) / Ctrl+C (SIGINT).
- Background jobs die when you log out (SIGHUP). Use `nohup cmd > out.log 2>&1 &`, or better, a **systemd service** (§27).

**systemd / `systemctl`** (expected) manages services (daemons):
```bash
sudo systemctl start|stop|restart|reload httpd
sudo systemctl enable httpd          # start at boot        (enable --now = enable + start)
sudo systemctl disable httpd
systemctl status httpd               # running? PID, last log lines
systemctl list-units --type=service
journalctl -u httpd -f               # follow a service's logs (journald)
journalctl -u httpd --since "1 hour ago"
```
The lecture uses `service httpd start`; that is the older SysV-style wrapper and still works. It also forgets **`enable`**, so the web server won't come back after a reboot.

**The lecturer's web-server exercise** (Amazon Linux, expected):
```bash
sudo dnf install httpd -y
sudo systemctl enable --now httpd
echo "<h1>Hello from $(hostname)</h1>" | sudo tee /var/www/html/index.html   # tee: because "sudo echo > file" fails
curl localhost                      # test on the server first
```
Then open **port 80** in the EC2 **security group** (inbound rule) and browse to `http://<public-ip>`.
- `sudo echo x > /var/www/html/index.html` fails: the **redirection is done by your non-root shell**. Use `| sudo tee`.

---

## 21. Networking basics

```bash
ping -c 4 google.com             # reachability (ICMP; many cloud firewalls block it)
curl -I https://example.com      # HTTP headers;  curl localhost:8080/actuator/health
curl -O https://wordpress.org/latest.zip      # download, keep name
curl -o tomcat.zip <url>                       # download, choose name
wget <url>                                     # download (often preinstalled on servers)
ip a                             # interfaces and IPs  (ifconfig = old net-tools, often not installed)
ip r                             # routes
hostname -I                      # this machine's IPs
ss -tulpn                        # listening TCP/UDP ports + process (netstat -tulpn = older)
sudo ss -tlpn | grep 8080        # who is using port 8080?
dig example.com / nslookup example.com   # DNS lookup
nc -zv host 5432                 # is a remote port open?
```
- The lecture lists `ping ifconfig`, which is a mix-up. `ifconfig` is a separate (deprecated) command; `ip a` replaces it.
- **Ports below 1024** (80, 443) need root. Run Spring Boot on 8080 behind **nginx**, or redirect with a firewall rule; don't run Java as root.
- **Two firewalls** sit between users and your app:
  - the cloud **security group**;
  - the OS firewall: `ufw` on Ubuntu, `firewalld` on RHEL (often off on cloud images).

  "Works with `curl localhost` but not from my browser" usually means one of these is blocking.

---

## 22. Environment variables

```
$ echo $USER $HOME $SHELL         → ankit /c/Users/ankit /bin/bash.exe   (real, Git Bash)
$ echo $PATH                      → list of directories searched for commands, separated by :
$ export COURSE=DevOpsWithAWS     → set + export to child processes
$ unset COURSE
$ env | sort                      → all exported variables
```
**Real test, exported vs not:**
```
$ A=1; export B=2; bash -c 'echo child sees A=[$A] B=[$B]'
child sees A=[] B=[2]
```
Only **exported** variables are inherited by child processes such as `java -jar`.

**Make them permanent:**

| Scope | Where |
|---|---|
| your interactive shells | `~/.bashrc` |
| your login shells | `~/.bash_profile` or `~/.profile` |
| all users | `/etc/environment`, `/etc/profile.d/*.sh` |
| one systemd service | `Environment=` / `EnvironmentFile=` in the unit (§27) |

After editing, run `source ~/.bashrc`.

**Java/Spring:**
- `export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64` and `export PATH=$JAVA_HOME/bin:$PATH`.
- Spring Boot reads env vars as properties: `SPRING_DATASOURCE_PASSWORD` → `spring.datasource.password` (used in parts 23 and 26). Keep secrets **out of** the jar and Git.

---

## 23. Shell scripting

**A script is a text file of commands.** The first line, the **shebang**, names the interpreter:
```bash
#!/bin/bash
```
**Running a script:**
```bash
chmod +x script.sh && ./script.sh   # uses the shebang; needs x permission (on real Linux)
bash script.sh                      # bash, regardless of shebang/permission
sh script.sh                        # sh — on Ubuntu/Debian that's DASH, not bash!
```
- The lecture runs everything with `sh`. On Amazon Linux `sh` is bash, so it works.
- On **Ubuntu**, `/bin/sh` is **dash** (since Ubuntu 6.10). It doesn't support bash features the lecture's scripts use: `for((i=1;…))`, `let NUM++`, the `function name()` keyword, `[[ … ]]`, `&>`. Those scripts fail there with "Syntax error" (expected).
- Run bash scripts with `bash` or `./`. Git Bash's `sh` is bash (real: `sh --version` → GNU bash 5.3), so this difference can't be seen on Windows.

### 23.1 Variables, input and output
```bash
NAME=ankit                 # no spaces around =
echo "Hello $NAME"         # double quotes expand variables;  '...' doesn't
read -p "Enter name: " FNAME
TODAY=$(date +%F)          # command substitution
```
Real pitfall: `NAME = ankit` → `bash: NAME: command not found`. With spaces, bash runs a command called `NAME`.

The lecture's rules say "no digits at start, no special characters, UPPERCASE recommended":
- Names may contain letters, digits and `_`, and must not start with a digit.
- UPPERCASE is the convention for **environment** variables. Many style guides use lowercase for script-local variables, so you never overwrite `PATH`, `USER`, `HOME` by accident.

### 23.2 Arithmetic (real)
```
$ printf '7\n2\n' | bash calc.sh
Add: 9 Sub: 5 Mul: 14 Div: 3 Mod: 1        ← $((7/2)) = 3: INTEGER only
$ awk 'BEGIN {print 7/2}'  → 3.5            (use awk or bc for decimals)
```
`let NUM++`, `((NUM++))` and `NUM=$((NUM+1))` are equivalent in bash.

### 23.3 Conditions
```bash
if [ "$NUM1" -eq "$NUM2" ]; then echo "Equal"
elif [ "$NUM1" -gt "$NUM2" ]; then echo "First is bigger"
else echo "Second is bigger"
fi
```

| Test | Meaning |
|---|---|
| `-eq -ne -gt -ge -lt -le` | numbers |
| `=` `!=` | strings (`==` inside `[[ ]]`) |
| `-z "$s"` / `-n "$s"` | empty / not empty |
| `-f` / `-d` / `-e` / `-r` / `-w` / `-x` | regular file / directory / exists / readable / writable / executable |
| `!` `&&` `\|\|` | not / and / or |

**Quoting bugs (real):**
```
$ F="my file.txt"; [ -f $F ]     → [: my: binary operator expected   (word splitting!)
$ [ -f "$F" ]                    → exit 0
$ X=; [ $X -eq 5 ]               → [: -eq: unary operator expected
```
Rule: **always quote variables**, `"$F"`. Or use bash's `[[ … ]]`, which doesn't word-split.

### 23.4 Loops (real)
```bash
for ((i=1; i<=3; i++)); do echo -n "$i "; done      # 1 2 3   (C-style, bash only)
for f in *.sh; do echo -n "$f "; done               # args.sh backup.sh calc.sh
NUM=4; while [ $NUM -le 6 ]; do echo -n "$NUM "; let NUM++; done   # 4 5 6
for i in {1..5}; do …; done                         # brace range
while read -r line; do echo "$line"; done < file.txt  # read a file line by line
```
`break` and `continue` work as in Java.

### 23.5 Functions
```bash
greeting() {                     # portable form (the lecture's "function greeting()" is bash-only)
    local who=${1:-all}          # local variable, default value "all"
    echo "Hello $who! Welcome to Telusko!"
    return 0                     # return = exit status (0–255), not a value
}
greeting            # Hello all! …
greeting Ankit      # Hello Ankit! …
result=$(greeting Ankit)   # "return a string" = capture its output
```
`fileManager` in the lecture uses `if [ -f "$FILENAME" ]` to cat an existing file or `touch` a new one. Note that it correctly quotes the variable in the test, but not in `cat $FILENAME`.

### 23.6 Command-line arguments (real)
```
$ bash args.sh Telusko "DevOps Learning" 4 5
Total Args/info passed : 4               ← $#
Script file name : args.sh               ← $0
First Command Line Arg : Telusko         ← $1
Second Command Line Arg : DevOps Learning
All Command Line Args : Telusko DevOps Learning 4 5   ← $*
-- "$*" vs "$@" loops:
  [*] Telusko DevOps Learning 4 5        ← "$*" = ONE string
  [@] Telusko                            ← "$@" = each argument separately (keeps "DevOps Learning" together)
  [@] DevOps Learning
  [@] 4
  [@] 5
Sum: 9                                   ← $(($3 + $4))
```
Other special variables:
- `$?`: exit status of the last command;
- `$$`: PID of this shell;
- `$!`: PID of the last background job;
- `${10}`: the 10th argument (braces needed);
- `shift`: drop `$1` and move the rest down.

Use **`"$@"`** to pass arguments on, e.g. `exec java -jar app.jar "$@"`.

### 23.7 Exit codes and safe scripts (real)
- Every command returns 0 (success) or 1–255 (failure).
- A script returns the code of its **last** command, or `exit n`.

The lecture's logging script, run here:
```
Regular message - 01
mkdir: cannot create directory 'java': File exists     ← error went to the TERMINAL, not the log
script exit=0                                          ← reported success anyway
myapp.log:
[2026-12-19 10:15:20] Script Execution Started
[2026-12-19 10:15:20] Script Execution Completed       ← log says "completed", no error recorded
```
**Defensive header** used in real automation:
```bash
#!/usr/bin/env bash
set -euo pipefail     # -e: stop at first failing command, -u: error on unset vars, pipefail: a failing pipe stage fails the pipe
```
Real: `set -e; mkdir java; echo "never printed"` → stops after the mkdir error, exit 1.

**Capture errors in the log too:**
```bash
exec >>"$LOG_FILE" 2>&1     # from here on, stdout AND stderr go to the log (the lecture's two exec lines)
trap 'log_message "FAILED at line $LINENO"' ERR
```
- Multi-line comments: `: <<'COMMENT' … COMMENT` (a here-doc fed to the no-op `:`). The lecture's `<<COMMENT` without `:` works too but tries to run nothing with that input.
- Single-line comments start with `#`.

### 23.8 The lecturer's practical scripts, reviewed

| Script | Issue (real or expected) | Better |
|---|---|---|
| **backup.sh**: `tar -czvf "$SOURCE_DIR/backup_….tar.gz" "$TARGET_DIR"` with both = `/home/ubuntu` | real: writes the archive **inside the folder being archived** → `tar: ./proj: file changed as we read it`; the **second run packed the previous backup** into the new one (backups nest and grow); names swapped; always prints "completed" | `SRC=/home/ubuntu/app; DEST=/backups; mkdir -p "$DEST"; tar -czf "$DEST/app_$(date +%F_%H%M).tar.gz" -C "$(dirname "$SRC")" "$(basename "$SRC")" && echo OK \|\| { echo FAILED >&2; exit 1; }` plus delete old ones: `find "$DEST" -name 'app_*.tar.gz' -mtime +7 -delete` |
| **log analyzer**: `grep -c "ERROR" /var/log/syslog` | `syslog` is a **file** (the notes call it a directory); exists on Ubuntu (rsyslog). RHEL uses `/var/log/messages`; Amazon Linux 2023 may have only the journal | `journalctl -p err --since today \| wc -l` works on any systemd distro |
| **system info**: `date`, `hostname`, `uptime`, `df -h`, `free -h` | fine (`uptime`/`free` don't exist in Git Bash: procps tools) | add `nproc`, `ip -br a`, `systemctl --failed` |
| **project structure**: `mkdir $1/src …` | breaks if the path has spaces; fails if it exists | `mkdir -p "$1"/{src,tests,docs,config}` and `touch "$1"/src/{app.js,main.css,index.html}` (brace expansion) |
| **logging** | errors not logged; exit 0 | §23.7 |

---

## 24. Scheduling with cron (expected)

The **cron daemon** (`crond`) wakes every minute and runs jobs whose schedule matches.

```bash
crontab -e      # edit YOUR cron table (opens an editor)
crontab -l      # list
crontab -r      # REMOVE ALL your jobs, without asking ("r" is next to "e" on the keyboard!); back up with crontab -l > cron.bak
```
```
┌───────── minute (0–59)
│ ┌─────── hour (0–23)
│ │ ┌───── day of month (1–31)
│ │ │ ┌─── month (1–12)
│ │ │ │ ┌─ day of week (0–6, Sunday = 0 or 7)
* * * * *  command
```

| Schedule | Meaning |
|---|---|
| `*/15 * * * *` | every 15 minutes |
| `0 5 * * *` | 05:00 every day |
| `0 17 * * 1-5` | 17:00 Monday–Friday |
| `30 2 1 * *` | 02:30 on the 1st of each month |
| `@reboot` | once at boot |

```
0 2 * * * /home/ubuntu/backup.sh >> /home/ubuntu/backup.log 2>&1
```
Cron gotchas:
1. **Minimal environment.** `PATH` is short and your `.bashrc` isn't loaded. Use **absolute paths** to scripts and programs, or set `PATH=` at the top of the crontab.
2. **Output is lost** (or mailed) unless you redirect it, as above.
3. The script must be executable with a correct shebang, or be called as `bash /path/script.sh`.
4. The service is named **`cron`** on Ubuntu but **`crond`** on RHEL/Amazon Linux (`systemctl status crond`). Amazon Linux 2023 doesn't install cron by default: `sudo dnf install cronie && sudo systemctl enable --now crond`, or use a **systemd timer**.
5. Times use the server's time zone (EC2 is usually UTC). Check with `timedatectl`.
6. Check expressions at a cron-expression helper before relying on them.

Spring has its own scheduler (`@Scheduled(cron = "0 0 5 * * *")`). Note that Spring cron has **6 fields**: seconds first.

---

## 25. Everyday command cheat-sheet by task

| Task | Command |
|---|---|
| where am I / who am I | `pwd`, `whoami`, `id`, `hostname` |
| what's big on disk | `df -h`, `du -sh * \| sort -h` |
| what's using memory/CPU | `free -h`, `top`/`htop` |
| is my app running / which port | `pgrep -a java`, `jps -l`, `ss -tlpn` |
| follow logs | `tail -f app.log`, `journalctl -u myapp -f` |
| find a file | `find / -name app.jar 2>/dev/null`, `locate app.jar` |
| find text in files | `grep -rn "Exception" /var/log/myapp/` |
| count requests per status code | `awk '{print $9}' access.log \| sort \| uniq -c` |
| replace in config | `sed -i.bak 's/a/b/' file` |
| download | `curl -O url`, `wget url` |
| copy to/from server | `scp`, `rsync` |
| compress / extract | `tar -czf x.tar.gz dir`, `tar -xzf x.tar.gz` |
| help | `man ls`, `ls --help`, `tldr ls` (if installed) |

---

## 26. Command-line shortcuts

| Keys | Action |
|---|---|
| Tab / Tab Tab | complete names / show options |
| ↑ ↓, Ctrl+R | history / reverse-search history |
| Ctrl+C | interrupt (SIGINT) the running command |
| Ctrl+Z | suspend (then `bg` / `fg`) |
| Ctrl+D | end of input (finishes `cat > file`; logs out at an empty prompt) |
| Ctrl+L | clear screen (`clear`) |
| Ctrl+A / Ctrl+E | start / end of line |
| `!!` / `sudo !!` | repeat last command / repeat it with sudo |

---

## 27. For Java developers: running a Spring Boot app on Linux (expected)

```bash
# 1. on the server: Java + a dedicated, unprivileged user
sudo dnf install -y java-21-amazon-corretto-headless      # or: sudo apt install -y openjdk-21-jre-headless
sudo useradd -r -m -d /opt/myapp -s /usr/sbin/nologin myapp   # -r system user, no login shell

# 2. from your laptop: copy the jar
scp -i mykey.pem target/myapp-0.0.1-SNAPSHOT.jar ec2-user@<ip>:/tmp/myapp.jar
#    on the server:
sudo mv /tmp/myapp.jar /opt/myapp/myapp.jar && sudo chown myapp:myapp /opt/myapp/myapp.jar

# 3. quick manual test
sudo -u myapp java -jar /opt/myapp/myapp.jar          # Ctrl+C to stop
```
**Run it as a systemd service.** This is the pattern shown in the Spring Boot docs ("Installing Spring Boot Applications"). Create `/etc/systemd/system/myapp.service`:
```ini
[Unit]
Description=myapp
After=network.target

[Service]
User=myapp
Group=myapp
WorkingDirectory=/opt/myapp
EnvironmentFile=/etc/myapp.env             # SPRING_DATASOURCE_PASSWORD=..., mode 600, owned by root
ExecStart=/usr/bin/java -Xms256m -Xmx512m -jar /opt/myapp/myapp.jar
SuccessExitStatus=143                      # JVM exits 143 on SIGTERM: treat as normal stop
Restart=on-failure
RestartSec=5

[Install]
WantedBy=multi-user.target
```
```bash
sudo systemctl daemon-reload                # after creating/editing a unit
sudo systemctl enable --now myapp
systemctl status myapp
journalctl -u myapp -f                      # the app's console output
curl localhost:8080/actuator/health
sudo systemctl restart myapp                # deploy a new jar: copy, then restart
```
- **Why not `nohup java -jar app.jar &`?** It has no restart on crash, no start at boot, no log management, and it's easy to end up with two copies running.
- systemd sends **SIGTERM** on stop, so the app shuts down gracefully (§20).
- Port 80/443: put **nginx** in front (`proxy_pass http://localhost:8080;`) and keep Java unprivileged on 8080.
- Logs: journald, or a file via `logging.file.name` with rotation (part 20, Log4j). Watch `df -h`: a full disk stops everything.
- This manual process is what **Ansible** (next part), Jenkins and Terraform automate.

---

## 28. Corrections to the lecturer's notes

| Lecture note says | Actually |
|---|---|
| `ls -l` = alphabetical order | `-l` = **long format**; alphabetical is the default |
| `ls -s` = see soft links | `-s` = sizes in blocks; soft links show as `l…` with `->` in `ls -l` |
| deleting the original deletes the soft link | the link stays, **dangling** |
| `find /home -mtime 30 -delete` deletes 30-day-old files | only files exactly 30 days old (tested); use `-mtime +30` |
| `sed -i 'n,5d'` | `n` must be a number, e.g. `'2,5d'` (tested: error) |
| `&>` redirects error messages | redirects **stdout and stderr**; bash-only |
| `rev` reverses words | reverses **characters** in each line |
| `ping ifconfig` | two different commands; `ip a` replaces `ifconfig` |
| `zip -r telusko.zip alien4.txt` adds a file | plain `zip telusko.zip alien4.txt` adds; `-r` recurses into directories |
| backup script | archives into its own source; nested backups (tested); variables swapped |
| logging script | errors not logged, exit 0, says "completed" (tested) |
| "`/var/log/syslog` directory holds all log files" | `syslog` is one **file** (Ubuntu); RHEL has `/var/log/messages`; systemd → `journalctl` |
| `sh script.sh` for all scripts | on Ubuntu `sh` = dash; bash syntax fails → `bash script.sh` |
| `useradd harsh` creates a home dir | on Ubuntu only with `-m` (or use `adduser`) |
| `systemctl status cron` | `crond` on RHEL/Amazon Linux; AL2023 needs `cronie` installed |
| `service httpd start` | `systemctl enable --now httpd` (also starts after reboot) |
| `sudo apt install openjdk-11-jdk` | use a current LTS (21/25); 11 is old |
| "AWS gives 750 free hours" | free-tier terms changed in 2025; check before use |

---

## 29. Common errors

| Message | Cause | Fix |
|---|---|---|
| `Permission denied` running `./script.sh` | no `x` bit | `chmod +x script.sh` or `bash script.sh` |
| `Permission denied (publickey)` | wrong key/user, or key not in `authorized_keys` | `ssh -i key.pem ec2-user@…` (Ubuntu: `ubuntu@`); `ssh -v` for details |
| `WARNING: UNPROTECTED PRIVATE KEY FILE!` | key readable by others | `chmod 400 key.pem` / `icacls` on Windows |
| `Connection timed out` (ssh/http) | security group / firewall / wrong IP | open the port for your IP; check the instance is running |
| `command not found` | not installed or not in `PATH` | install the package; `echo $PATH`; use a full path (cron!) |
| `NAME: command not found` in a script | spaces around `=` | `NAME=value` |
| `[: …: binary/unary operator expected` | unquoted / empty variable in `[ ]` | `"$VAR"` or `[[ ]]` |
| `Syntax error: "(" unexpected` / `let: not found` | bash script run by `sh` (dash) | `bash script.sh` / proper shebang + `./` |
| `$'\r': command not found` | script saved with Windows CRLF line endings | `sed -i 's/\r$//' script.sh` or `dos2unix`; set editor/Git to LF |
| `sudo: unable to …`, `user is not in the sudoers file` | no sudo rights | add to `wheel`/`sudo` group via an admin |
| `No space left on device` | full disk (often logs) | `df -h`, `du -sh /var/log/*`, clean/rotate |
| `Address already in use` | port taken | `ss -tlpn \| grep :8080`, stop the old process |
| `Unable to locate package` (apt) | stale index | `sudo apt update` |
| `rm: cannot remove: Directory not empty` (rmdir) | not empty | `rm -r` (carefully) |

---

## Quick Revision

| Concept | One-liner |
|---|---|
| OS | layer between programs and hardware; kernel does the real work |
| Linux | kernel (Torvalds, 1991, GPL); distro = kernel + GNU tools + packages |
| Distro families | RHEL/Amazon Linux/Fedora (`dnf`, rpm) vs Debian/Ubuntu (`apt`, deb) |
| Architecture | applications → shell → kernel (system calls) → hardware |
| File system | one tree from `/`; `/etc` config, `/var/log` logs, `/home` users, `/opt` apps, `/tmp` temp |
| File types | `-` file, `d` dir, `l` link (first char of `ls -l`) |
| `ls -ltr` | long, by time, oldest first |
| View files | `cat -n`, `tac`, `head`/`tail -n`, **`tail -f`**, `less` |
| `grep` | `-i -n -v -c(lines!) -o -r -l -w -E -A/-B/-C`; exit 0/1/2 |
| `sed` | `s/a/b/g`, `3d`, `$d`, `2,5d`, `-n '/x/p'`, `3i`, `$a`, `-i.bak` |
| `awk` | fields `$1…`, `NR`, `NF`, `-F,`, `pattern {action}`, `END {}` |
| Redirection | `>` `>>` `<` `2>` `&>` / `> f 2>&1`, `\|`, `tee`, `/dev/null`, `&&` `\|\|` |
| `find` | `-name -iname -type f/d -empty -mmin/-mtime ±n -size -exec -delete` (`+30` = older than 30) |
| Links | hard = same inode, survives deletion; soft = path, dangles if target removed |
| Archives | `tar -czvf` / `-tzf` / `-xzf -C`; zip/unzip; jar = zip |
| Users/groups | `useradd -m`, `passwd`, `usermod -aG`, `userdel -r`, `/etc/passwd`, `/etc/group`, `id` |
| sudo | `visudo` only; `%wheel` / `%sudo` groups; least privilege |
| Permissions | rwx = 4/2/1 for u/g/o; 644 files, 755 dirs, 600/400 keys; never 777 |
| umask | 022 → files 644, dirs 755 |
| `chmod` / `chown` | what may be done / who owns it |
| SSH | keys (`ssh-keygen`, `authorized_keys`, `~/.ssh/config`), `scp`, `rsync`; `sshd -t` before restart |
| Packages | `apt update && apt install`, `dnf install`; Java via openjdk/Corretto |
| Processes | `ps aux`, `top`, `free -h`, `df -h`, `kill` (TERM) before `kill -9`; exit 143/137 |
| systemd | `systemctl start/stop/restart/enable --now/status`, `journalctl -u name -f` |
| Networking | `ip a`, `ss -tulpn`, `curl`, `ping`, `dig`; security group + OS firewall |
| Env vars | `export`; only exported reach children; `~/.bashrc`; Spring reads `SPRING_*` |
| Scripts | shebang, `bash` not `sh` on Ubuntu, quote `"$VAR"`, `"$@"`, `$?`, `set -euo pipefail` |
| Cron | `m h dom mon dow cmd`; `crontab -e/-l/-r`; absolute paths, redirect output |
| Spring Boot on Linux | unprivileged user + systemd unit (`SuccessExitStatus=143`) + journald + nginx in front |

---

## Check Yourself

1. What is the difference between "Linux" and "Ubuntu"?
<details><summary>Answer</summary>Linux is the kernel. Ubuntu is a distribution: the Linux kernel plus GNU tools, the apt package manager, an installer and defaults.</details>

2. Name the four layers of Linux architecture and what the shell does.
<details><summary>Answer</summary>Hardware, kernel, shell, applications. The shell reads your command line, expands and parses it, then asks the kernel (system calls such as fork/execve) to start the programs and connect their input and output.</details>

3. Which directories hold configuration, logs and users' files?
<details><summary>Answer</summary><code>/etc</code> for configuration, <code>/var/log</code> for logs, <code>/home/&lt;user&gt;</code> for users (and <code>/root</code> for root).</details>

4. What do `ls -l`, `ls -ltr` and `ls -s` really show?
<details><summary>Answer</summary><code>-l</code>: long format (type, permissions, links, owner, group, size, date). <code>-ltr</code>: long format sorted by time, oldest first. <code>-s</code>: size in blocks. None of them is about "alphabetical" or "soft links".</details>

5. How do you watch a growing application log on a server?
<details><summary>Answer</summary><code>tail -f app.log</code> (<code>tail -F</code> also survives log rotation), or <code>journalctl -u myapp -f</code> for a systemd service.</details>

6. `grep -c java f1.txt` printed 1 though "java" appears three times. Why, and how do you count occurrences?
<details><summary>Answer</summary><code>-c</code> counts matching lines, and all three are on one line. Use <code>grep -o java f1.txt | wc -l</code>, which gave 3.</details>

7. What do `sed 's/hello/hi/2'` and `sed 's/hello/hi/2g'` produce for "hello hello hello"?
<details><summary>Answer</summary><code>hello hi hello</code> and <code>hello hi hi</code>.</details>

8. Why does `sed '/python/p' f1.txt` print the python line twice?
<details><summary>Answer</summary>sed prints every line by default, and <code>p</code> prints the matching line again. Use <code>sed -n '/python/p'</code> to print only matches.</details>

9. Write an awk command for the total and average of column 4.
<details><summary>Answer</summary><code>awk '{s+=$4} END {print "total", s, "avg", s/NR}' employee.txt</code> (real: total 250000, avg 62500).</details>

10. What's the difference between `2>`, `&>` and `> file 2>&1`?
<details><summary>Answer</summary><code>2&gt;</code> redirects only stderr. <code>&amp;&gt; file</code> (bash) and <code>&gt; file 2&gt;&amp;1</code> (portable) send both stdout and stderr to the file. In dash, <code>&amp;&gt;</code> means "background, then truncate the file".</details>

11. Which `find` deletes files older than 30 days, and why is the lecture's version wrong?
<details><summary>Answer</summary><code>find /path -type f -mtime +30 -delete</code>. <code>-mtime 30</code> matches only files that are 30 to 31 days old (the test found only <code>exactly30.txt</code>, not the 40-day-old file). Run without <code>-delete</code> first.</details>

12. After `rm ft.txt`, what happens to a hard link and to a soft link pointing to it?
<details><summary>Answer</summary>The hard link still has the data (same inode, link count dropped from 2 to 1, content readable). The soft link remains but dangles: <code>cat</code> says "No such file or directory" until a file with that name exists again.</details>

13. Why does `usermod -G docker harsh` (without `-a`) cause trouble?
<details><summary>Answer</summary><code>-G</code> without <code>-a</code> replaces all of harsh's supplementary groups with just docker, removing e.g. sudo or wheel. Use <code>usermod -aG docker harsh</code>, and log in again for it to take effect.</details>

14. Why edit sudoers with `visudo`?
<details><summary>Answer</summary>It locks the file and checks the syntax before saving. A syntax error in <code>/etc/sudoers</code> can break sudo completely and lock you out of root.</details>

15. Convert `rwxr-x---` to a number, and say what `chmod 644` and `chmod 400 key.pem` are for.
<details><summary>Answer</summary>750. 644 = rw-r--r--, the normal file permission. 400 = r--------, a private key readable only by its owner; ssh refuses keys readable by others.</details>

16. With `umask 022`, why are new files 644 and directories 755?
<details><summary>Answer</summary>Files start from 666 and directories from 777; the umask bits (022) are removed, giving 644 and 755.</details>

17. What does `x` mean on a directory?
<details><summary>Answer</summary>Permission to enter it (<code>cd</code>) and access entries inside by name. Without <code>r</code> you can't list it; without <code>x</code> you can't use what's inside even if you know the names.</details>

18. You set `PasswordAuthentication yes` and restarted sshd, but password login still fails. What do you check?
<details><summary>Answer</summary>Drop-in files in <code>/etc/ssh/sshd_config.d/</code> that may override it (e.g. cloud-image settings). <code>sudo sshd -T | grep -i passwordauth</code> shows the effective value. Also the user's password, the security group, and <code>sshd -t</code> for syntax.</details>

19. Why `kill` before `kill -9`, especially for a Spring Boot service registered in Eureka?
<details><summary>Answer</summary>SIGTERM lets the app shut down gracefully: finish requests, close pools, deregister from Eureka. SIGKILL can't be caught. Real test: TERM ran the trap and exited 0; -9 printed "Killed" with status 137 and no cleanup. In part 26 the killed instance stayed registered and kept getting traffic.</details>

20. Why does `sudo echo hi > /var/www/html/index.html` fail, and what works?
<details><summary>Answer</summary>The redirection is done by your own non-root shell before sudo runs. Use <code>echo hi | sudo tee /var/www/html/index.html</code>.</details>

21. Your web server works with `curl localhost` but not from the browser. Name two likely causes.
<details><summary>Answer</summary>The cloud security group doesn't allow the port (80/8080) inbound, or the OS firewall (ufw/firewalld) blocks it. Also check that the app listens on 0.0.0.0, not only 127.0.0.1.</details>

22. A variable is set in your shell but `java -jar app.jar` doesn't see it. Why?
<details><summary>Answer</summary>It wasn't exported. Only exported variables are inherited by child processes (real test: <code>A=1; export B=2</code> → child saw only B). Use <code>export</code>, or an <code>EnvironmentFile=</code> in a systemd unit.</details>

23. A lecture script works on Amazon Linux with `sh script.sh` but fails on Ubuntu. Why?
<details><summary>Answer</summary>On Ubuntu <code>/bin/sh</code> is dash, which lacks bash features like <code>for((…))</code>, <code>let</code>, <code>function name()</code>, <code>[[ ]]</code> and <code>&amp;&gt;</code>. Run it with <code>bash script.sh</code>, or <code>./script.sh</code> with a <code>#!/bin/bash</code> shebang.</details>

24. What's the difference between `"$*"` and `"$@"`?
<details><summary>Answer</summary><code>"$*"</code> joins all arguments into one string. <code>"$@"</code> keeps each argument separate, preserving ones with spaces (real: "DevOps Learning" stayed one argument). Use <code>"$@"</code> to pass arguments on.</details>

25. What two problems did the lecturer's logging script show when run?
<details><summary>Answer</summary>The <code>mkdir</code> error went to the terminal instead of the log, and the script exited 0 with "Script Execution Completed" logged. Use <code>exec &gt;&gt;"$LOG" 2&gt;&amp;1</code>, <code>set -euo pipefail</code> and a trap on ERR.</details>

26. What's wrong with the lecturer's backup script?
<details><summary>Answer</summary>It writes the tar.gz inside the directory it is archiving: tar warns "file changed as we read it", and the next run includes the previous backup (tested: the second archive contained <code>backup_20261219.tar.gz</code>). The source and target variables are swapped, and it reports success without checking tar's exit status.</details>

27. Write a cron line that runs `/home/ubuntu/backup.sh` at 02:00 daily and keeps its output, and name two cron pitfalls.
<details><summary>Answer</summary><code>0 2 * * * /home/ubuntu/backup.sh &gt;&gt; /home/ubuntu/backup.log 2&gt;&amp;1</code>. Pitfalls: minimal PATH/environment (use absolute paths); output lost unless redirected; <code>crontab -r</code> deletes everything without asking; the service is <code>crond</code> on RHEL/Amazon Linux; server time zone (UTC).</details>

28. Why run a Spring Boot jar as a systemd service rather than `nohup java -jar &`, and why `SuccessExitStatus=143`?
<details><summary>Answer</summary>systemd starts it at boot, restarts it on failure, collects logs in journald, runs it as an unprivileged user, and stops it with SIGTERM for a graceful shutdown. The JVM exits with 143 (128+15) on SIGTERM, and <code>SuccessExitStatus=143</code> tells systemd that's a normal stop, not a failure.</details>
