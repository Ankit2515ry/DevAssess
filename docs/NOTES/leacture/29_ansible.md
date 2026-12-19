# Ansible

- **Video:** [starts at 57:10:25](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=205825s)
- **Lecturer's material:** there is no code repo. The lecturer's DevOps course notes contain three Ansible lectures:
  - [`24_…ansible1.md`](https://github.com/hacker123shiva/DevOps-with-AWS/blob/main/markdown_notes/24_lect_13_Apr_2025_ansible1.md): setup, inventory, ad-hoc commands, YAML;
  - [`25_…ansible2.md`](https://github.com/hacker123shiva/DevOps-with-AWS/blob/main/markdown_notes/25_lect_26_Apr_2025_ansible2.md): playbooks, variables, handlers, tags, Vault;
  - [`26_…ansible3.md`](https://github.com/hacker123shiva/DevOps-with-AWS/blob/main/markdown_notes/26_lect_27_Apr_2025_ansible3.md): roles, Tower, Tomcat;
  - plus two board-work PDFs in the same repo. A copy is in [navinreddy20/devops-notes](https://github.com/navinreddy20/devops-notes).
- **How these notes were made:** written from those notes and the official docs ([docs.ansible.com](https://docs.ansible.com)). The playbooks were **reviewed, not run**: there is no Linux control node here (§3).
  - Problems in the lecturer's examples are fixed inline and listed in §21.
  - Versions checked on PyPI (December 2026): **ansible-core 2.22.1**, which needs **Python ≥ 3.13** on the control node; the `ansible` community package is 15.1.0.

This part continues from part 28: everything you did by hand over SSH (install packages, copy files, start services), Ansible does on many servers at once.

---

## 1. Why configuration management?

You have 3 servers today and 50 tomorrow. Each needs Java installed, a user created, a config file copied, and a service started.

Doing it by hand over SSH is **slow, error-prone and not repeatable**: "it works on server 7 but not on server 12". Shell scripts help, but they:
- run the same commands blindly every time (`mkdir` fails the second time: part 28 §23.7);
- don't report what changed;
- get messy across many hosts.

**Configuration management** tools describe the *desired state* ("httpd installed and running, this `index.html` in place"). The tool makes each server match it.

| Tool | Language | Agent on servers? | Model |
|---|---|---|---|
| **Ansible** | YAML playbooks | **no**, uses SSH (WinRM for Windows) | **push** from a control node |
| Puppet | Puppet DSL | yes | pull (agents ask the master) |
| Chef | Ruby DSL | yes | pull |
| SaltStack | YAML | usually (minions) | push/pull |

**Ansible facts:**
- Created by **Michael DeHaan** (first release 2012).
- **Red Hat** bought it in 2015, and IBM owns Red Hat (2019).
- Open source (GPL). Written in Python.
- Modules run with the **Python on the managed node**.

Uses (lecture): configuration management, application deployment, task automation, orchestration (ordered multi-server steps such as "update DB, then app servers one by one, then the load balancer").

**Ansible vs Terraform** (part 31): Terraform *creates* infrastructure (VMs, networks, buckets); Ansible *configures what's inside* the VMs. They are often used together: Terraform launches 3 EC2s, Ansible installs Java and the app on them.

---

## 2. Architecture

```
                         ┌───────────────────────┐
  inventory (hosts) ───► │   Control Node (CN)   │ ◄─── playbook.yml
                         │ ansible installed     │
                         └──┬────────┬────────┬──┘
                       SSH  │        │        │  (copies a small Python module,
                            ▼        ▼        ▼   runs it, reads JSON result, deletes it)
                         [MN-1]   [MN-2]   [MN-3]   Managed Nodes: only SSH + Python needed
```

| Term | Meaning |
|---|---|
| **Control node** | machine where Ansible is installed and run (Linux/macOS; **not Windows**, use WSL) |
| **Managed node** | target server; needs SSH and Python, **no agent** |
| **Inventory** | list of managed nodes, in **groups** (`/etc/ansible/hosts` by default) |
| **Module** | unit of work (`ansible.builtin.dnf`, `copy`, `service`, `user` …), ~ a function |
| **Task** | one call of a module with arguments |
| **Play** | hosts + tasks (+ vars, handlers) |
| **Playbook** | YAML file with one or more plays |
| **Ad-hoc command** | one module run from the command line, no playbook |
| **Role** | reusable, structured bundle of tasks/files/templates/handlers (§16) |
| **Collection** | distribution format for modules/roles/plugins (e.g. `amazon.aws`) |
| **Facts** | data gathered from each host (OS, IPs, memory…) |

**Idempotency** is the central idea:
- A good task checks the current state and changes something **only if needed**.
- Running a playbook twice gives `changed` the first time and `ok` the second time.
- It is safe to re-run, unlike a plain `mkdir`.

**C++ analogy:**
- A module is like a function `ensure_installed("httpd")`, not `install("httpd")`.
- It compares current and desired state and returns `{changed: true/false}`.

---

## 3. Setting up the lab (the lecturer's steps, with fixes)

The lecture uses **3 Amazon Linux EC2 instances**: 1 control node and 2 managed nodes, all in the same VPC, so they reach each other by **private IP**.

**Step 1: on ALL nodes, an `ansible` user with passwordless sudo:**
```bash
sudo useradd ansible          # Ubuntu: sudo useradd -m -s /bin/bash ansible
sudo passwd ansible
sudo visudo                   # add:   ansible ALL=(ALL) NOPASSWD: ALL
```
Passwordless sudo lets playbooks use `become: true` without asking for a password. For real setups, prefer a file in `/etc/sudoers.d/`.

**Step 2: temporarily allow password SSH login on the managed nodes,** only so `ssh-copy-id` can install the key:
```bash
sudo vi /etc/ssh/sshd_config       # PasswordAuthentication yes   (check /etc/ssh/sshd_config.d/ too: part 28 §18)
sudo sshd -t && sudo systemctl restart sshd
```
**Fix:** the lecture note sets `PermitEmptyPasswords yes`. That is the wrong option, and dangerous: it allows logins to accounts with **no password**. The option you need is `PasswordAuthentication yes`. Set it back to `no` after the keys are copied.

**Step 3: install Ansible on the control node only:**
```bash
sudo su - ansible
# option A: OS package (simple)
sudo dnf install -y ansible-core          # if your distro packages it; Ubuntu: sudo apt install -y ansible
# option B: pip (lecture)
sudo dnf install -y python3-pip
python3 -m pip install --user ansible     # = pip3 install ansible
ansible --version
```
- **Python version matters.** ansible-core 2.22 needs Python ≥ 3.13 *on the control node*. With an older system Python (e.g. 3.9), pip silently installs an **older** ansible-core that still supports it.
- Use `pipx install ansible-core` or a newer Python if you need the latest.
- Managed nodes also need a supported Python. Check the ansible-core support matrix.

**Step 4: SSH key from the control node to the managed nodes:**
```bash
ssh-keygen -t ed25519                     # as user ansible, Enter for defaults
ssh-copy-id ansible@172.31.30.10          # each managed node's PRIVATE IP; asks the password once
ssh ansible@172.31.30.10                  # must now log in WITHOUT a password
```
**Step 5: inventory:**
```bash
sudo mkdir -p /etc/ansible && sudo vi /etc/ansible/hosts
```
```ini
[webservers]
172.31.30.10
172.31.80.88

[dbservers]
172.31.45.20
```
**Step 6: test:**
```
$ ansible all -m ping
172.31.30.10 | SUCCESS => {
    "changed": false,
    "ping": "pong"
}
...
```
`ping` here is **not** ICMP ping. It checks SSH login plus a usable Python on the node and returns `pong` (expected output).

Security groups must allow **port 22** from the control node to the managed nodes, and port 80 to the web servers for the website example.

---

## 4. Inventory in depth

**INI format** (`/etc/ansible/hosts` or any file passed with `-i`):
```ini
web1 ansible_host=172.31.30.10
web2 ansible_host=172.31.80.88 http_port=8080      # inline host variable

[webservers]
web1
web2

[dbservers]
db1 ansible_host=172.31.45.20

[app:children]          # group of groups
webservers
dbservers

[all:vars]              # variables for everyone
ansible_user=ansible
ansible_ssh_private_key_file=~/.ssh/id_ed25519
ansible_python_interpreter=/usr/bin/python3

[webservers]
www[01:05].example.com  # range: www01 … www05
```
**YAML format** (same thing):
```yaml
all:
  vars:
    ansible_user: ansible
  children:
    webservers:
      hosts:
        web1: { ansible_host: 172.31.30.10 }
        web2: { ansible_host: 172.31.80.88, http_port: 8080 }
    dbservers:
      hosts:
        db1: { ansible_host: 172.31.45.20 }
```
- Built-in groups: **`all`** (every host) and **`ungrouped`**.
- **Host patterns:**
  - `webservers`, `web1`;
  - `webservers:dbservers` (union);
  - `webservers:&prod` (intersection);
  - `all:!db1` (exclude).
- Commands to inspect:
  - `ansible-inventory --graph` / `--list` shows what Ansible sees;
  - `ansible webservers --list-hosts`.
- Use a **project-local inventory** (`-i inventory.ini`, or set it in `ansible.cfg`) instead of editing `/etc/ansible/hosts` with sudo.
- **Dynamic inventory:** on AWS, the `amazon.aws.aws_ec2` inventory plugin lists instances by tags. New servers appear automatically, with no IPs to copy.

**`ansible.cfg`.** The first one found wins:
1. `ANSIBLE_CONFIG` environment variable;
2. `./ansible.cfg`;
3. `~/.ansible.cfg`;
4. `/etc/ansible/ansible.cfg`.

```ini
[defaults]
inventory = ./inventory.ini
remote_user = ansible
host_key_checking = False      # lab only: skips the "yes/no" fingerprint prompt for new hosts
forks = 10                     # how many hosts in parallel (default 5)
```

---

## 5. Ad-hoc commands

`ansible <pattern> -m <module> -a "<args>" [options]`: one task, no playbook. Good for quick checks.

```bash
ansible all -m ping
ansible all -m shell -a "date"                 # lecture
ansible all -m shell -a "uptime"
ansible all -m command -a "df -h"              # command: no shell features (|, >, $VAR) — safer
ansible webservers -m yum -a "name=git" -b     # lecture's command needs -b (become/sudo) to install!
ansible webservers -m ansible.builtin.dnf -a "name=git state=present" -b
ansible all -m copy -a "src=./index.html dest=/tmp/index.html"
ansible all -m service -a "name=httpd state=restarted" -b
ansible all -m setup -a "filter=ansible_distribution*"   # facts
ansible all -m user -a "name=deploy state=present" -b
```
- The lecture's `ansible webservers -m yum -a "name=git"` has no `-b`. Installing needs root, so it fails with a "This command has to be run under the root user" style error.
- **`command` vs `shell`:**
  - `command` runs the program directly;
  - `shell` runs it through `/bin/sh`, so pipes and redirects work.
  - Prefer real modules (`dnf`, `copy`, `service`) over either: modules are idempotent, while `shell` always reports `changed`.

| Option | Meaning |
|---|---|
| `-i FILE` | inventory |
| `-b` / `--become` | sudo |
| `-u USER` | SSH user |
| `-k` / `-K` | ask SSH password / ask sudo password |
| `-f 10` | forks (parallel hosts) |
| `-v … -vvvv` | verbosity |
| `--check` / `--diff` | dry run / show file differences |

---

## 6. YAML in 2 minutes

Playbooks are YAML. The lecture's example:
```yaml
---                     # optional document start
employee:               # mapping (dict): key: value
  id: 1
  name: Rohan
  address:              # nested mapping: indentation = structure (SPACES only, never tabs)
    city: Bengaluru
    country: India
  skills:               # list: "- item"
    - java
    - python
    - devOps
```
Rules and traps:
- **Indentation** defines structure. Use 2 spaces consistently; tabs are an error.
- `key: value` needs **a space after the colon**.
- Strings usually need no quotes, **except** a value that starts with `{{ }}` (§9), contains `: `, or starts with special characters (`*`, `&`, `@`, `%`).
- `yes/no/true/false/on/off` become booleans in YAML 1.1. Quote them if you mean text, e.g. Norway's country code `"NO"`.
- Inline forms: `[a, b]` and `{ k: v }`.
- `...` ends a document (optional; the lecturer writes it at the end of playbooks).

**C++/Java analogy:** a mapping is a `std::map<string, any>` / `Map<String,Object>`, and a list is a `vector`/`List`. Same data model as JSON (JSON is valid YAML).

---

## 7. Playbooks

A playbook is a **list of plays**. A play has three main sections (lecture: host section, variable section, task section):

```yaml
---
- name: Configure web servers           # play name (shown in output)
  hosts: webservers                     # HOST section: which inventory pattern
  become: true                          # run tasks with sudo
  vars:                                 # VARIABLE section
    package_name: httpd
  tasks:                                # TASK section: run top to bottom, on all hosts in parallel
    - name: Install {{ package_name }}
      ansible.builtin.dnf:
        name: "{{ package_name }}"
        state: present
```
**The lecturer's playbooks, in order** (with modern module names, FQCN = fully qualified collection name):

`01-ping.yml`
```yaml
---
- hosts: all
  tasks:
    - name: Ping all managed nodes
      ansible.builtin.ping:
      remote_user: ansible
```
`02-create-file.yml`
```yaml
---
- hosts: all
  tasks:
    - name: Create file in all managed nodes
      ansible.builtin.file:
        path: /home/ansible/alien.txt
        state: touch              # note: "touch" updates the timestamp → reports changed EVERY run
```
`03-install-git.yml` (the lecture's assignment: do the same for Maven)
```yaml
---
- hosts: all
  become: true
  tasks:
    - name: Installing Git in all Managed Nodes
      ansible.builtin.yum:        # works on Amazon Linux / RHEL; ansible.builtin.package is distro-neutral
        name: git
        state: latest             # "latest" upgrades every run; "present" only ensures installed
```
`04-website-hosting.yml` (only the `webservers` group)
```yaml
---
- hosts: webservers
  become: true
  tasks:
    - name: install httpd package
      ansible.builtin.yum:
        name: httpd
        state: latest
    - name: copy index.html file
      ansible.builtin.copy:
        src: index.html                       # relative to the playbook directory (or files/)
        dest: /var/www/html/index.html
    - name: start httpd server
      ansible.builtin.service:
        name: httpd
        state: started
        enabled: true                         # added: also start after reboot
```
Then browse to the public IP of each web server (port 80 open in the security group).

**Running and checking playbooks** (lecture):
```bash
ansible-playbook 04-website-hosting.yml --syntax-check    # YAML/playbook structure only
ansible-playbook 04-website-hosting.yml --list-hosts      # which hosts would be affected
ansible-playbook 04-website-hosting.yml --list-tasks
ansible-playbook 04-website-hosting.yml --check           # dry run: report what WOULD change
ansible-playbook 04-website-hosting.yml --check --diff    # …and show file differences
ansible-playbook 04-website-hosting.yml --step            # confirm each task (y/n/c)
ansible-playbook 04-website-hosting.yml -v / -vv / -vvv / -vvvv   # more and more detail (-vvvv shows SSH)
ansible-playbook site.yml --limit web1                    # only some hosts
ansible-playbook site.yml --start-at-task "copy index.html file"
```
**Reading the output** (expected shape):
```
PLAY [webservers] ***************************************************
TASK [Gathering Facts] **********************************************
ok: [172.31.30.10]
TASK [install httpd package] ****************************************
changed: [172.31.30.10]
...
PLAY RECAP **********************************************************
172.31.30.10 : ok=4  changed=3  unreachable=0  failed=0  skipped=0  rescued=0  ignored=0
```
- On a **second run** the same playbook should show `changed=0`: idempotency.
- With `state: latest` there could still be changes when updates exist.
- `ok` = already correct; `changed` = Ansible changed something; `failed` stops that host; `unreachable` = SSH problem.

---

## 8. Common modules

| Module | Purpose | Example args |
|---|---|---|
| `ping` | connectivity + Python | — |
| `dnf` / `yum` / `apt` / `package` | packages | `name: git state: present` |
| `service` / `systemd_service` | services | `name: httpd state: started enabled: true` |
| `copy` | copy a file from control node (or `content:`) | `src: index.html dest: /var/www/html/` |
| `template` | copy a **Jinja2** template with variables filled in | `src: app.conf.j2 dest: /etc/app.conf` |
| `file` | create dir/file/link, set mode/owner | `path: /opt/app state: directory mode: "0755"` |
| `lineinfile` / `blockinfile` | ensure a line/block in a file | `path: /etc/ssh/sshd_config regexp: '^PasswordAuthentication' line: 'PasswordAuthentication no'` |
| `user` / `group` | accounts | `name: deploy groups: wheel append: true` |
| `get_url` / `unarchive` | download / extract | `url: … dest: …` |
| `git` | clone/update a repo | `repo: … dest: … version: main` |
| `command` / `shell` | run commands (last resort) | `cmd: ./build.sh` with `creates:` for idempotency |
| `debug` | print a value | `msg: "{{ ansible_hostname }}"` / `var: result` |
| `setup` | gather facts | — |
| `wait_for` | wait for a port/file | `port: 8080 timeout: 60` |
| `uri` | call an HTTP endpoint | `url: http://localhost:8080/actuator/health` |

`ansible-doc ansible.builtin.copy` shows the docs and examples in the terminal; `ansible-doc -l` lists modules.

---

## 9. Variables

**Syntax:** `{{ variable_name }}` (Jinja2). When a value **starts** with `{{`, quote the whole value (`name: "{{ package_name }}"`); otherwise YAML thinks it's a dict.

Valid names use letters, digits and `_`, starting with a letter. **No hyphens:** the PDF version of the lecture uses `package-name`, and Jinja reads `{{ package-name }}` as `package` **minus** `name`.

**The lecture's 4 kinds:**

**1. Runtime (extra) variables:** passed on the command line, **highest priority**.
```yaml
- hosts: webservers
  become: true
  tasks:
    - name: install {{ package_name }}
      ansible.builtin.yum:
        name: "{{ package_name }}"
        state: latest
    - name: start {{ package_name }}
      ansible.builtin.service:
        name: "{{ package_name }}"
        state: started
```
```bash
ansible-playbook web.yml --extra-vars "package_name=httpd"     # short: -e package_name=httpd
ansible-playbook web.yml -e @vars.yml                           # from a file
```
**2. Playbook variables:**
```yaml
- hosts: webservers
  become: true
  vars:
    package_name: httpd
  tasks: …
```
In the PDF version, `vars: package_name: httpd webserver` is used only in the task *names*, while the module still has `name: httpd` hard-coded. The variable has to be used in the module arguments to have any effect.

**3. Group variables:** a file named after the group, in `group_vars/` **next to the inventory** (or the playbook):
```
/etc/ansible/hosts
/etc/ansible/group_vars/webservers.yml    →  package_name: java
/etc/ansible/group_vars/dbservers.yml     →  package_name: mysql
/etc/ansible/group_vars/all.yml           →  for every host
```
The lecture's assignment: one playbook with `hosts: all` installs `{{ package_name }}`. Web servers get Java and DB servers get MySQL. The package names depend on the distro, e.g. `java-21-amazon-corretto`, `mariadb105-server`.

**4. Host variables:** `host_vars/<inventory hostname or IP>.yml`, e.g. `host_vars/172.31.30.10.yml`, for one server's specifics.

Creating these under `/etc/ansible` needs `sudo mkdir`. A **project directory** avoids that:
```
myproject/
├── ansible.cfg
├── inventory.ini
├── group_vars/{all.yml, webservers.yml}
├── host_vars/web1.yml
└── site.yml
```
**Precedence** (simplified, low → high):
1. role defaults;
2. inventory vars, `group_vars/all`, other `group_vars`, `host_vars`;
3. facts;
4. play `vars`, `vars_files`;
5. role vars;
6. task vars, `set_fact`/`register`;
7. **`-e` extra vars (always win)**.

The full list (22 levels) is in the docs under "Variable precedence".

**Registering results and conditions:**
```yaml
- name: Check Java version
  ansible.builtin.command: java -version
  register: java_check            # save the module's result
  ignore_errors: true
  changed_when: false             # a read-only command never "changes" anything

- name: Show it
  ansible.builtin.debug:
    var: java_check.stderr        # java -version prints to STDERR

- name: Install Java only if missing
  ansible.builtin.dnf:
    name: java-21-amazon-corretto-headless
    state: present
  when: java_check.rc != 0        # condition (no {{ }} in when)
```
**Loops:**
```yaml
- name: Install tools
  ansible.builtin.dnf:
    name: "{{ item }}"
    state: present
  loop: [git, maven, tree]        # for lists of packages, passing the list to name: is faster
```
**Facts** are gathered automatically at the start of each play ("Gathering Facts"), e.g. `ansible_hostname`, `ansible_os_family`, `ansible_default_ipv4.address`, `ansible_memtotal_mb`.
- Use them in `when: ansible_os_family == "Debian"`.
- Set `gather_facts: false` to skip them (faster) when not needed.

---

## 10. Handlers and tags

**Handlers.** Tasks run in order. A **handler** runs **only if a task that notifies it reported `changed`**, and only **once**, at the **end of the play**, however many tasks notified it.

Typical case: restart a service only when its config file changed.

```yaml
- hosts: webservers
  become: true
  vars:
    package_name: httpd
  tasks:
    - name: installing httpd
      ansible.builtin.yum:
        name: "{{ package_name }}"
        state: latest
      tags: [install]

    - name: start and enable httpd          # added: the service must run even if the file didn't change
      ansible.builtin.service:
        name: "{{ package_name }}"
        state: started
        enabled: true
      tags: [install]

    - name: copy index.html
      ansible.builtin.copy:
        src: index.html
        dest: /var/www/html/index.html
      tags: [copy]
      notify: restart httpd                 # must match the handler's name exactly

  handlers:                                  # separate section, same level as tasks
    - name: restart httpd
      ansible.builtin.service:
        name: "{{ package_name }}"
        state: restarted
```
**Lecture fixes:**
- The PDF version puts the handler inside `tasks:` (so it's just a normal task), writes `yum` without a colon, and uses `package-name`.
- The markdown version is correct, but its only "start httpd" step is a **handler**. If `index.html` was already up to date, nothing notifies it, so httpd may never be started. Start the service in a normal task, and use the handler only to *restart* on change (as the roles lecture does).
- A failing task normally stops handlers from running. `--force-handlers` or `meta: flush_handlers` changes that.

**Tags** let you run or skip part of a playbook:
```bash
ansible-playbook 05-handlers.yml --list-tags
ansible-playbook 05-handlers.yml --tags "copy"              # only tasks tagged copy
ansible-playbook 05-handlers.yml --skip-tags "install,copy" # everything else
```
The special tags `always` and `never` force a task to always or never run unless asked.

---

## 11. Templates (Jinja2)

`copy` sends a file as-is. **`template`** fills in variables and logic first. Files usually end in `.j2`:

`templates/index.html.j2`
```html
<h1>Welcome to {{ ansible_hostname }}</h1>
<p>Environment: {{ env_name | default('dev') | upper }}</p>
{% if ansible_os_family == "RedHat" %}<p>Running on Red Hat family</p>{% endif %}
<ul>{% for s in skills %}<li>{{ s }}</li>{% endfor %}</ul>
```
```yaml
- name: Render home page
  ansible.builtin.template:
    src: index.html.j2
    dest: /var/www/html/index.html
    mode: "0644"
  notify: restart httpd
```
Each server gets its own page (its hostname). Filters (`| default`, `| upper`, `| to_json`) transform values.

Typical Java use: `application.properties.j2` with `server.port={{ app_port }}` and `spring.datasource.url={{ db_url }}`.

---

## 12. Error handling and control

```yaml
- name: Try something risky
  block:
    - ansible.builtin.command: /opt/app/migrate.sh
  rescue:                                   # like catch
    - ansible.builtin.debug: { msg: "migration failed, rolling back" }
  always:                                   # like finally
    - ansible.builtin.debug: { msg: "done" }
```

| Keyword | Effect |
|---|---|
| `ignore_errors: true` | continue on failure |
| `failed_when: "'ERROR' in out.stdout"` | define failure yourself |
| `changed_when: false` | read-only tasks don't report changes |
| `creates: /path` (command/shell) | skip if the file exists, giving idempotency for scripts |
| `serial: 1` (play level) | rolling update: one host at a time |
| `delegate_to: localhost` | run a task on another host (e.g. call the load balancer) |
| `run_once: true` | e.g. DB migration only once |

---

## 13. Ansible Vault: secrets

Never commit passwords in plain text. **Vault** encrypts files (AES-256):
```bash
ansible-vault create secrets.yml                # new encrypted file
ansible-vault encrypt secrets.yml               # encrypt an existing file (lecture: a playbook)
ansible-vault view secrets.yml                  # show decrypted (the lecture's "view encrypt" is a typo)
ansible-vault edit secrets.yml                  # decrypt in an editor, re-encrypt on save
ansible-vault decrypt secrets.yml               # back to plain text (careful)
ansible-vault rekey secrets.yml                 # change password
ansible-vault encrypt_string 'S3cret!' --name db_password   # encrypt ONE value to paste into a vars file
```
Run with the password:
```bash
ansible-playbook site.yml --ask-vault-pass
ansible-playbook site.yml --vault-password-file ~/.vault_pass    # file mode 600, NOT in Git (CI/CD)
```
An encrypted file starts with `$ANSIBLE_VAULT;1.1;AES256`.
- It's usually better to encrypt **variable files** (`group_vars/all/vault.yml`) than whole playbooks. The logic stays readable in code review; only secrets are hidden.
- Add `no_log: true` to tasks that handle secrets, so they don't appear in logs.

---

## 14. Check mode, linting, testing

- `--check --diff` before touching production.
- **`ansible-lint`** (`pip install ansible-lint`) catches bad practice:
  - missing FQCN;
  - `latest` without reason;
  - `shell` where a module exists;
  - YAML style problems.
- **Molecule** tests roles in containers or VMs.
- Make every playbook **idempotent**: the second run should report `changed=0`.

---

## 15. Collections and Ansible Galaxy

- **ansible-core** = the engine plus `ansible.builtin` modules.
- **`ansible`** (the big package) = ansible-core plus many **collections** (`community.general`, `amazon.aws`, `community.mysql`, …).

```bash
ansible-galaxy collection install amazon.aws      # e.g. EC2 modules, aws_ec2 inventory plugin
ansible-galaxy role install geerlingguy.java      # community role from galaxy.ansible.com
ansible-galaxy collection list
```
A `requirements.yml` lists the collections and roles a project needs (`ansible-galaxy install -r requirements.yml`), similar to a `pom.xml`.

---

## 16. Roles

As playbooks grow, one big file becomes hard to manage. A **role** splits it into a standard folder layout that can be reused across playbooks and projects (lecture 3).

```bash
sudo su - ansible
cd ~ && mkdir roles && cd roles
ansible-galaxy init apache        # creates the skeleton
tree apache                       # sudo dnf install tree
```
```
apache/
├── defaults/main.yml     # default variables (LOWEST precedence, meant to be overridden)
├── vars/main.yml         # role variables (high precedence)
├── tasks/main.yml        # ★ the tasks (entry point)
├── handlers/main.yml     # ★ handlers
├── files/                # ★ static files for copy (src: index.html finds files/index.html)
├── templates/            # .j2 files for template
├── meta/main.yml         # author, platforms, dependencies on other roles
├── tests/                # inventory + test.yml
└── README.md
```
The lecturer's role:

`roles/apache/tasks/main.yml`
```yaml
---
- name: install httpd
  ansible.builtin.yum:
    name: httpd
    state: present
- name: start and enable httpd        # added (see §10)
  ansible.builtin.service:
    name: httpd
    state: started
    enabled: true
- name: copy index.html
  ansible.builtin.copy:
    src: index.html                   # → roles/apache/files/index.html
    dest: /var/www/html/index.html
  notify: restart apache
```
`roles/apache/files/index.html`
```html
<h1>data</h1>
```
`roles/apache/handlers/main.yml`
```yaml
---
- name: restart apache
  ansible.builtin.service:
    name: httpd
    state: restarted
```
`~/runsetup.yml`: the **playbook stays tiny**:
```yaml
---
- hosts: webservers
  become: true
  roles:
    - apache
```
```bash
ansible-playbook runsetup.yml
```
- Ansible looks for roles in `./roles/` next to the playbook, then in `roles_path` (`~/.ansible/roles`, `/etc/ansible/roles`).
- Pass variables: `roles: [{ role: apache, http_port: 8080 }]`.
- `import_role` / `include_role` use a role inside `tasks:`.

**C++/Java analogy:**
- A role is like a library or module with a fixed folder convention: `tasks/main.yml` is `main()`, `defaults` are default parameters, `files`/`templates` are resources.
- The playbook is the application that links the roles together.

---

## 17. Ansible Tower / AWX / Automation Platform

- **Ansible Tower** (lecture) was Red Hat's **paid** web UI and API for Ansible. It is now part of **Red Hat Ansible Automation Platform (AAP)** ("automation controller").
- **AWX** is the free, open-source upstream project.
- Features:
  - web UI to run playbooks;
  - role-based access control (who may run what, on which inventory);
  - stored credentials (people run jobs without seeing SSH keys or Vault passwords);
  - schedules;
  - job history and logs;
  - REST API (called from Jenkins, part 30);
  - surveys (forms for extra vars).

---

## 18. Web servers and the lecturer's Tomcat deployment

**Web server vs application server:**
- A **web server** (Apache httpd, nginx, IIS) serves static files and proxies requests.
- An **application server / servlet container** (Tomcat, Jetty, WildFly/JBoss, GlassFish, WebLogic, WebSphere) runs Java web apps (`.war`).
- The lecture's list mixes both kinds.

**Tomcat:**
- Apache's open-source servlet container, written in Java; default port **8080**.
- Folders:
  - `bin/` (`startup.sh`, `shutdown.sh`, `catalina.sh`);
  - `conf/` (`server.xml` ports and connectors, `tomcat-users.xml` admin users);
  - **`webapps/`** (drop a `.war` here and it deploys automatically);
  - `logs/` (`catalina.out`);
  - `lib/`;
  - `temp/`;
  - `work/`.
- In part 9 (Servlets & JSP) and the Spring MVC parts, Tomcat ran **embedded**. Here it is a standalone server, and the app is packaged as a `.war` (`<packaging>war</packaging>`).

**Manual steps (lecture):**
```bash
mvn clean package                              # → target/myapp.war
cp target/myapp.war ~/apache-tomcat-10.1.x/webapps/
sh ~/apache-tomcat-10.1.x/bin/startup.sh
# open port 8080 in the security group → http://<ip>:8080/myapp/
```
**The same with Ansible (a `tomcat` role, sketch):**
```yaml
# roles/tomcat/defaults/main.yml
tomcat_version: "10.1.XX"          # pick the current 10.1.x / 11.0.x release
tomcat_home: /opt/tomcat
app_war: myapp.war

# roles/tomcat/tasks/main.yml
- name: Java
  ansible.builtin.dnf: { name: java-21-amazon-corretto-headless, state: present }
- name: tomcat user
  ansible.builtin.user: { name: tomcat, system: true, shell: /sbin/nologin, create_home: false }
- name: Download and unpack Tomcat
  ansible.builtin.unarchive:
    src: "https://archive.apache.org/dist/tomcat/tomcat-10/v{{ tomcat_version }}/bin/apache-tomcat-{{ tomcat_version }}.tar.gz"
    dest: /opt
    remote_src: true
    creates: "/opt/apache-tomcat-{{ tomcat_version }}"
- name: Stable symlink /opt/tomcat
  ansible.builtin.file: { src: "/opt/apache-tomcat-{{ tomcat_version }}", dest: "{{ tomcat_home }}", state: link }
- name: Ownership
  ansible.builtin.file: { path: "/opt/apache-tomcat-{{ tomcat_version }}", owner: tomcat, group: tomcat, recurse: true }
- name: systemd unit
  ansible.builtin.template: { src: tomcat.service.j2, dest: /etc/systemd/system/tomcat.service }
  notify: restart tomcat
- name: Deploy WAR
  ansible.builtin.copy: { src: "{{ app_war }}", dest: "{{ tomcat_home }}/webapps/{{ app_war }}", owner: tomcat }
  notify: restart tomcat
- name: Tomcat running
  ansible.builtin.systemd_service: { name: tomcat, state: started, enabled: true, daemon_reload: true }
- name: Wait for the app
  ansible.builtin.uri: { url: "http://localhost:8080/{{ app_war | regex_replace('\\.war$','') }}/", status_code: 200 }
  register: r
  retries: 10
  delay: 5
  until: r.status == 200
```
The **Tomcat Manager / admin console** (`/manager/html`) needs a user with role `manager-gui` in `conf/tomcat-users.xml`. By default it accepts only localhost requests (`webapps/manager/META-INF/context.xml`). Don't expose it to the internet.

**Spring Boot jar instead of WAR.** Same idea, reusing the systemd unit from part 28 §27:
```yaml
- hosts: webservers
  become: true
  vars: { app_name: myapp, app_jar: ../target/myapp-0.0.1-SNAPSHOT.jar }
  tasks:
    - ansible.builtin.dnf: { name: java-21-amazon-corretto-headless, state: present }
    - ansible.builtin.user: { name: "{{ app_name }}", system: true, home: "/opt/{{ app_name }}" }
    - ansible.builtin.copy: { src: "{{ app_jar }}", dest: "/opt/{{ app_name }}/{{ app_name }}.jar", owner: "{{ app_name }}" }
      notify: restart app
    - ansible.builtin.template: { src: app.service.j2, dest: "/etc/systemd/system/{{ app_name }}.service" }
      notify: restart app
    - ansible.builtin.systemd_service: { name: "{{ app_name }}", state: started, enabled: true, daemon_reload: true }
  handlers:
    - name: restart app
      ansible.builtin.systemd_service: { name: "{{ app_name }}", state: restarted, daemon_reload: true }
```
Add `serial: 1` and a health check (`uri` on `/actuator/health`) for **rolling deployments** without downtime.

---

## 19. Using Ansible from Windows

The control node can't be native Windows. Options:
- **WSL 2** (`wsl --install`, then `sudo apt install ansible` in Ubuntu);
- a Linux VM or EC2 control node (lecture);
- a Docker container.

Windows machines can be *managed* nodes over **WinRM** or SSH, using `ansible.windows` modules (`win_feature`, `win_service`, …).

---

## 20. Ansible in the bigger pipeline

```
Developer push → Jenkins (part 30): build + test → artifact (jar/war/image)
              → Terraform (part 31): create/update EC2, security groups, RDS
              → Ansible: install Java/Tomcat, deploy artifact, restart, health-check
```
- Jenkins can call `ansible-playbook` directly (the **Ansible plugin**, or an `sh` step).
- It can also call AWX / AAP via the API.

---

## 21. Corrections to the lecturer's notes

| Lecture says | Correct / better |
|---|---|
| `PermitEmptyPasswords yes` to allow password SSH | wrong and dangerous; use `PasswordAuthentication yes` **temporarily** for `ssh-copy-id`, then back to `no` |
| `ansible webservers -m yum -a "name=git"` | needs `-b` (sudo) to install packages |
| `ansible-vault view encrypt <file>` | `ansible-vault view <file>` |
| PDF: `package-name` variable | hyphens aren't allowed; `package_name` |
| PDF: handler written inside `tasks:`, `yum` without `:` | handlers go under `handlers:`; `yum:` |
| PDF: `package_name: httpd webserver` used only in task names | use the variable in the module arguments |
| service only started by a handler | start/enable in a task; handler only restarts on change |
| `state: touch` / `state: latest` | `touch` and `latest` change things every run (not idempotent); prefer `state: file`/`present` unless intended |
| `service httpd start` style, no `enabled` | `state: started` + `enabled: true` |
| editing `/etc/ansible/hosts`, `group_vars` with sudo | project-local `inventory.ini`, `ansible.cfg`, `group_vars/` in your repo (versioned in Git) |
| short module names (`yum`, `copy`) | FQCN (`ansible.builtin.copy`) recommended (ansible-lint) |
| `pip3 install ansible` | fine, but note Python version → ansible-core version (2.22 needs Python ≥ 3.13) |
| Webserver list: Tomcat, JBoss, WebLogic, IIS … | IIS/httpd are web servers; Tomcat/JBoss/WebLogic/WebSphere are Java application servers |
| "Ansible Tower" | now Red Hat Ansible Automation Platform (automation controller); free upstream = AWX |

---

## 22. Common errors

| Message | Cause | Fix |
|---|---|---|
| `UNREACHABLE! … Permission denied (publickey…)` | key not copied / wrong `ansible_user` | `ssh-copy-id`; test `ssh user@ip` manually; `-vvvv` |
| `UNREACHABLE! … Connection timed out` | security group / wrong IP (use private IP inside the VPC) | open port 22 from the control node |
| `Host key verification failed` / fingerprint prompt | first contact | `ssh` once manually, or `host_key_checking = False` in a lab |
| `Missing sudo password` | `become` without NOPASSWD | `-K`, or a sudoers NOPASSWD rule |
| `This command has to be run under the root user` / permission denied on install | no `become` | `become: true` / `-b` |
| `ERROR! Syntax Error while loading YAML` / `mapping values are not allowed here` | indentation, tabs, missing space after `:` | `--syntax-check`; consistent 2 spaces |
| `We were unable to read either as JSON nor YAML… found unacceptable key (unhashable type)` | `name: {{ var }}` without quotes | `name: "{{ var }}"` |
| `'package' is undefined` | hyphenated or misspelled variable | valid names (`package_name`) |
| `The handler … was not found` / handler never runs | `notify` name ≠ handler name, or the task didn't change | match names exactly; remember handlers run only on change |
| `No package matching 'x' found` | wrong package name for the distro | check `dnf search` / `apt search`; use `when: ansible_os_family` |
| `Failed to find required executable "python"` / interpreter warnings | old/missing Python on the node | install `python3`; set `ansible_python_interpreter` |
| `ERROR! the role 'apache' was not found` | role not in `./roles` or `roles_path` | put it next to the playbook or set `roles_path` |
| `Decryption failed (no vault secrets were found…)` | vault file without password | `--ask-vault-pass` / `--vault-password-file` |

---

## Quick Revision

| Concept | One-liner |
|---|---|
| Ansible | agentless, push-based config management over SSH; YAML; Python modules; Red Hat |
| Control vs managed node | where Ansible runs (Linux/macOS) / targets (SSH + Python) |
| Inventory | hosts in groups (`[webservers]`), `all`, `children`, host vars, dynamic inventory (aws_ec2) |
| `ansible.cfg` | `./ansible.cfg` beats `~/.ansible.cfg` beats `/etc/ansible/ansible.cfg` |
| Ad-hoc | `ansible <pattern> -m <module> -a "<args>" -b` |
| Idempotency | describe desired state; second run → `changed=0` |
| Playbook | list of plays: `hosts`, `become`, `vars`, `tasks`, `handlers` |
| Run options | `--syntax-check`, `--list-hosts`, `--check --diff`, `--step`, `-v…-vvvv`, `--limit`, `--tags` |
| Modules | `dnf/yum/apt/package`, `service`, `copy`, `template`, `file`, `lineinfile`, `user`, `command/shell` (last resort) |
| Variables | `{{ var }}` (quote at start); extra-vars (highest), play vars, `group_vars/`, `host_vars/`, facts |
| `register` / `when` / `loop` | capture result / condition / iterate |
| Handlers | run once at play end, only when notified by a *changed* task |
| Tags | `--tags`, `--skip-tags`, `--list-tags` |
| Templates | Jinja2 `.j2` with variables, filters, `{% if %}`, `{% for %}` |
| Vault | `create/encrypt/view/edit/decrypt/encrypt_string`; `--ask-vault-pass` |
| Roles | `ansible-galaxy init`; `tasks/ handlers/ files/ templates/ defaults/ vars/ meta/` |
| Galaxy / collections | `ansible-galaxy collection install amazon.aws` |
| Tower / AWX / AAP | web UI, RBAC, credentials, schedules, API |
| Tomcat | servlet container on 8080; `webapps/` auto-deploys WARs; `bin/startup.sh` |

---

## Check Yourself

1. What does "agentless" mean for Ansible, and what must a managed node have?
<details><summary>Answer</summary>No Ansible software runs permanently on the servers. The control node connects over SSH, copies a small Python module, runs it and removes it. Managed nodes need SSH access (a user with a key, plus sudo for <code>become</code>) and a supported Python.</details>

2. How does Ansible differ from Terraform?
<details><summary>Answer</summary>Terraform provisions infrastructure (VMs, networks, buckets) and tracks it in state. Ansible configures software and files inside existing machines. They are often combined: Terraform creates EC2s, Ansible installs Java and the app.</details>

3. What is idempotency, and which lecture tasks are not idempotent?
<details><summary>Answer</summary>Running the same playbook again changes nothing if the system already matches (<code>changed=0</code>). <code>file … state: touch</code> (updates the timestamp each run), <code>yum … state: latest</code> (upgrades whenever updates exist) and <code>shell</code>/<code>command</code> tasks report changes every run unless you use <code>creates</code>/<code>changed_when</code>.</details>

4. What's wrong with `PermitEmptyPasswords yes` in the setup notes?
<details><summary>Answer</summary>It allows SSH logins to accounts that have no password, which is a security hole, and it doesn't enable password authentication. The needed setting is <code>PasswordAuthentication yes</code>, only until <code>ssh-copy-id</code> has installed the keys.</details>

5. `ansible all -m ping` returns "pong". What exactly was tested?
<details><summary>Answer</summary>That Ansible can SSH into each host with the configured user and key, and that a usable Python runs there. It is not an ICMP ping.</details>

6. Write an INI inventory with groups `webservers` (2 hosts) and `dbservers` (1 host), plus a parent group `app` containing both.
<details><summary>Answer</summary><code>[webservers]</code> web1, web2; <code>[dbservers]</code> db1; <code>[app:children]</code> webservers, dbservers. Optionally add <code>ansible_host=</code> IPs and <code>[all:vars] ansible_user=ansible</code>.</details>

7. `command` vs `shell` module, and why prefer real modules?
<details><summary>Answer</summary><code>command</code> runs a program directly (no pipes, redirects or variables). <code>shell</code> runs through <code>/bin/sh</code>. Both are not idempotent and always report changed. Modules like <code>dnf</code>, <code>copy</code> and <code>service</code> check state first and report accurately.</details>

8. Name the three sections of a play the lecture mentions, plus one more.
<details><summary>Answer</summary>Hosts (<code>hosts:</code>, often with <code>become:</code>), variables (<code>vars:</code>) and tasks (<code>tasks:</code>). Also <code>handlers:</code>, <code>roles:</code>, <code>vars_files:</code>, <code>gather_facts:</code>.</details>

9. What do `--syntax-check`, `--list-hosts`, `--check` and `--step` do?
<details><summary>Answer</summary>Validate the playbook structure; show which hosts would be targeted; dry-run, reporting what would change without changing it (add <code>--diff</code> for file differences); ask for confirmation before each task.</details>

10. Why must `name: {{ package_name }}` be quoted, and why is `package-name` invalid?
<details><summary>Answer</summary>A YAML value starting with <code>{</code> is parsed as a dictionary, so write <code>name: "{{ package_name }}"</code>. Jinja reads a hyphen as subtraction (<code>package - name</code>); variable names may only use letters, digits and underscores.</details>

11. List the four variable types from the lecture and which one wins.
<details><summary>Answer</summary>Runtime (<code>--extra-vars</code>/<code>-e</code>), playbook (<code>vars:</code>), group (<code>group_vars/&lt;group&gt;.yml</code>) and host (<code>host_vars/&lt;host&gt;.yml</code>). Extra vars always have the highest precedence.</details>

12. How would one playbook install Java on web servers and MySQL on DB servers (the lecture assignment)?
<details><summary>Answer</summary><code>group_vars/webservers.yml</code>: <code>package_name: &lt;java package&gt;</code>; <code>group_vars/dbservers.yml</code>: <code>package_name: &lt;mysql/mariadb package&gt;</code>. Then a play with <code>hosts: all</code>, <code>become: true</code> and a package task using <code>name: "{{ package_name }}"</code>.</details>

13. When exactly does a handler run?
<details><summary>Answer</summary>Only if at least one task that notifies it reports <code>changed</code>. It runs once, at the end of the play (or at <code>meta: flush_handlers</code>), even if notified several times. Not after a failure unless <code>--force-handlers</code>.</details>

14. In the lecture's handlers example the service is started only by the handler. What can go wrong?
<details><summary>Answer</summary>If <code>index.html</code> is already identical, the copy task reports ok, the handler is never notified, and httpd might never be started (e.g. after a reboot without <code>enabled</code>). Start and enable the service in a normal task; use the handler to restart on changes.</details>

15. How do you run only the copy tasks, and how do you skip install and copy?
<details><summary>Answer</summary><code>ansible-playbook 05-handlers.yml --tags copy</code> and <code>--skip-tags "install,copy"</code>. List the tags with <code>--list-tags</code>.</details>

16. `copy` vs `template`?
<details><summary>Answer</summary><code>copy</code> transfers the file unchanged. <code>template</code> renders a Jinja2 file first (variables, facts, filters, loops, conditions), so each host can get its own content, e.g. <code>application.properties.j2</code>.</details>

17. How do you keep a DB password in Git safely with Ansible?
<details><summary>Answer</summary>Put it in an Ansible Vault-encrypted vars file (<code>ansible-vault create group_vars/all/vault.yml</code>) or use <code>ansible-vault encrypt_string</code>. Run with <code>--ask-vault-pass</code> or <code>--vault-password-file</code> (kept out of Git), and add <code>no_log: true</code> on tasks that use it.</details>

18. What does `ansible-galaxy init apache` create, and which folders did the lecture use?
<details><summary>Answer</summary>A role skeleton: <code>defaults/</code>, <code>vars/</code>, <code>tasks/</code>, <code>handlers/</code>, <code>files/</code>, <code>templates/</code>, <code>meta/</code>, <code>tests/</code>, <code>README.md</code>. The lecture used <code>tasks/main.yml</code> (install and copy), <code>files/index.html</code> and <code>handlers/main.yml</code> (restart apache), called from <code>runsetup.yml</code> with <code>roles: [apache]</code>.</details>

19. `defaults/main.yml` vs `vars/main.yml` in a role?
<details><summary>Answer</summary>Defaults have the lowest precedence and are meant to be overridden by inventory or playbook variables. Role vars have high precedence and are for values that shouldn't normally change.</details>

20. What were Ansible Tower and AWX, and what do they add?
<details><summary>Answer</summary>Tower was Red Hat's paid web UI and API for Ansible, now the automation controller in Ansible Automation Platform. AWX is the free upstream. They add a web UI, RBAC, stored credentials, schedules, job history and a REST API.</details>

21. How is a WAR deployed to standalone Tomcat, and how does that differ from the earlier Spring Boot parts?
<details><summary>Answer</summary>Build a <code>.war</code> (<code>mvn clean package</code>), copy it into <code>tomcat/webapps/</code>, start Tomcat (<code>bin/startup.sh</code> or a systemd service), and open port 8080. Spring Boot normally embeds Tomcat inside an executable jar, so you run <code>java -jar</code> instead.</details>

22. How would you deploy a new version to 4 servers without downtime using Ansible?
<details><summary>Answer</summary>Use <code>serial: 1</code> (or a small batch) in the play, copy the new artifact, notify a restart handler (or <code>meta: flush_handlers</code>), then wait for <code>/actuator/health</code> with <code>uri</code> + <code>until</code> before moving to the next host. Optionally take each host out of the load balancer with <code>delegate_to</code>.</details>

23. Why can't you run Ansible natively on Windows, and what do you do instead?
<details><summary>Answer</summary>The control node needs a POSIX system (it relies on fork and Unix tools). Use WSL 2, a Linux VM/EC2 control node, or a container. Windows hosts can still be managed nodes via WinRM or SSH.</details>
