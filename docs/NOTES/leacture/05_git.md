# Git

- **Video:** [starts at 19:04:46](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=68686s)
- **Reference:** [git-scm.com/docs](https://git-scm.com/docs) and the free book [Pro Git](https://git-scm.com/book) (the video lists no source repo for Git)
- **Tested with:** Git 2.56 on Windows 11, with a local folder in place of GitHub. The GitHub website steps, SSH login and Linux install were not run here.

`git` commands are the same on Linux, Command Prompt and PowerShell.

## 1. What Is Version Control

Without it, people save copies:

```text
project.zip   project_new.zip   project_final.zip   project_final2.zip
```

You cannot see what changed, who changed it, or why. Two people cannot easily work on the same files.

A **Version Control System (VCS)** records every version of your project. It lets you:

- see **who** changed **what**, **when** and **why**
- go back to an older version
- work with others on the same code
- try an idea without breaking the working code

## 2. Types of Version Control

### Local

The history is kept on **one computer**. Examples: SCCS, RCS.

Problem: no teamwork, and if the disk fails, everything is lost.

### Centralized (CVCS)

The lecturer's diagram:

```text
                     Server
                  [ Repository ]
               /        |        \
     update / commit    |     update / commit
             /          |          \
     Working copy   Working copy   Working copy
     Developer 1    Developer 2    Developer 3
```

One server has the whole history. Each developer has only the current files. Examples: CVS, Subversion (SVN), Perforce.

Problem: if the server is down, nobody can commit. If the server is lost and has no backup, the history is lost.

### Distributed (DVCS)

**Every developer has the full repository**, with the whole history. Examples: **Git**, Mercurial.

```text
          GitHub  [ Repository ]
            /        |        \
        push/pull push/pull push/pull
          /          |          \
   [Repository] [Repository] [Repository]
    Developer 1  Developer 2  Developer 3
```

| | Local | Centralized | Distributed |
|---|---|---|---|
| History is on | One computer | The server | Every computer |
| Teamwork | No | Yes | Yes |
| Commit without internet | Yes | No | **Yes** |
| Server is lost | - | History is lost | Any copy can restore it |

## 3. Git, GitHub and a Little History

| Git | GitHub |
|---|---|
| A program on your computer | A website that stores Git repositories |
| Works without internet | Needs internet |
| Makes the versions | Adds sharing, pull requests and issues |

GitLab and Bitbucket are alternatives to GitHub.

### History

- The developers of the **Linux kernel** used a tool called BitKeeper. In 2005 they lost the right to use it for free.
- **Linus Torvalds**, who created Linux, wrote Git in April 2005.
- His goals: fast, distributed, safe against damaged data, and good with thousands of branches.
- Junio Hamano has maintained Git since later in 2005.
- GitHub started in 2008. Microsoft bought it in 2018.

## 4. Installing Git

| System | How |
|---|---|
| Windows | Download from <https://git-scm.com/downloads>, or `winget install Git.Git` |
| Ubuntu, Debian | `sudo apt install git` |
| Amazon Linux, Fedora | `sudo dnf install git` |
| Mac | `brew install git` |

```bash
git --version
```

On Windows this also installs **Git Bash**, a terminal where Linux commands such as `ls -l` work.

### Getting help

```bash
git help commit      # full documentation, opens in the browser on Windows
git commit -h        # short list of options
```

## 5. git config

Tell Git who you are. Every commit stores this name and email:

```bash
git config --global user.name "Your Name"
git config --global user.email "you@example.com"
git config --global init.defaultBranch main
```

The email is visible to everyone in public repositories. GitHub can give you a private `noreply` address under **Settings → Emails**.

`user.name` is **not** a login. It is only written into commits.

| Level | Applies to | File |
|---|---|---|
| `--system` | All users of the computer | Git's `etc/gitconfig` |
| `--global` | All **your** repositories | `.gitconfig` in your home folder |
| `--local` (default) | This repository | `.git/config` |

The closest one wins: local over global over system. So you can use another email for one project: run the command inside it without `--global`.

```bash
git config --list                  # all settings
git config --list --show-origin    # and the file each one comes from
git config user.name               # one value
git config --global --unset user.name
git config --global core.editor "code --wait"     # VS Code for messages
```

## 6. Your First Repository

A **repository (repo)** is a project folder that Git watches.

```bash
mkdir demo
cd demo
git init
```

`git init` creates the hidden folder **`.git`**. It holds the whole history. If you delete it, your files stay but the history is gone.

```bash
git status                     # what is the situation?
git add App.java               # choose what to save
git commit -m "Add App class"  # save it
git log                        # see the history
```

## 7. The Three Areas

```text
 Working Directory  --git add-->  Staging Area  --git commit-->  Repository
  files you edit                   next commit                   commit history
                                                                     |
                                                                  git push
                                                                     v
                                                                  GitHub
```

| Area | Meaning |
|---|---|
| **Working directory** | The files you see and edit |
| **Staging area** (index) | What will go into the next commit |
| **Repository** | All saved commits, in `.git` |

**Why a staging area?** You changed five files, but only two belong to the bug fix. Add those two, commit, then commit the rest separately. Each commit then has one clear purpose.

## 8. States of a File

```text
 Untracked --add--> Staged --commit--> Unmodified --edit--> Modified
                      ^                                        |
                      +------------------add-------------------+
```

| State | Meaning |
|---|---|
| **Untracked** | New file, Git does not follow it yet |
| **Staged** | Will be in the next commit |
| **Unmodified** (committed) | Same as in the last commit |
| **Modified** | Changed since the last commit, not staged |

`git status -s` is the short form. It has two columns: left is the staging area, right is the working directory.

| Code | Meaning |
|---|---|
| `??` | Untracked |
| `A ` | Added (new and staged) |
| `M ` | Modified and staged |
| ` M` | Modified, not staged |
| `MM` | Staged, then changed again |
| `D ` | Deleted |
| `R ` | Renamed |

`MM` shows something important: `git add` saves the file **as it is now**. If you edit it again, you must `add` it again.

## 9. Saving Changes: add and commit

| Command | What it does |
|---|---|
| `git add App.java` | Stage one file |
| `git add src/` | Stage a folder |
| `git add .` | Stage all changes in this folder and below |
| `git add -A` | Stage all changes in the whole repository |
| `git add -u` | Stage changes to tracked files only, no new files |
| `git add -p` | Choose part by part. Good for checking your own work |
| `git commit -m "msg"` | Commit with a message |
| `git commit` | Opens an editor for a longer message |
| `git commit -am "msg"` | Add and commit **tracked** files in one step |
| `git commit --amend` | Replace the last commit: fix the message or add a forgotten file |

**`-am` skips new files.** Those need `git add` first.

**`--amend` creates a new commit with a new hash.** Do not use it on a commit you already pushed and share with others.

### Good commit messages

- Start with a verb, as an order: `Add login page`, `Fix divide by zero`.
- Keep the first line at about 50 characters.
- Say **why** in the text below, if it is not obvious.
- One commit, one purpose. `changes` and `final` help nobody.

## 10. Seeing What Changed: diff

| Command | Compares |
|---|---|
| `git diff` | Working directory with staging area |
| `git diff --staged` | Staging area with last commit (`--cached` is the same) |
| `git diff HEAD` | Working directory with last commit |
| `git diff abc123 def456` | Two commits |
| `git diff main feature` | Two branches |
| `git diff --stat` | Only file names and number of lines |

```diff
@@ -1 +1,2 @@
 hello
+world
```

`+` is an added line and `-` is a removed line. `@@ -1 +1,2 @@` gives the line numbers in the old and the new version.

If `git diff` shows nothing after `git add`, that is normal. Use `--staged`.

## 11. Removing, Renaming and Ignoring

| Command | What it does |
|---|---|
| `git rm App.java` | Deletes the file **and** stages the deletion |
| `git rm --cached App.java` | Stops tracking it, but **keeps it on your disk** |
| `git mv A.java B.java` | Renames and stages |
| `git clean -n` | Shows which untracked files would be deleted |
| `git clean -f` | Deletes them. They cannot be restored |

Git does not store renames. It sees that a deleted and an added file are similar, and shows `R  A.java -> B.java`. `git log --follow B.java` shows the history from before the rename too.

### .gitignore

A file named `.gitignore` lists what Git should not track:

```text
target/
build/
.idea/
.vscode/
*.log
.env
```

| Pattern | Meaning |
|---|---|
| `*.log` | All files ending in `.log` |
| `target/` | A folder |
| `!important.log` | But keep this one |
| `# text` | Comment |

**`.gitignore` does not affect files that are already tracked.** First stop tracking them:

```bash
git rm --cached app.log
git commit -m "Stop tracking app.log"
```

`git check-ignore -v app.log` tells you which rule ignores a file.

**Never commit passwords or keys.** Deleting the file in a later commit does not help, because the old commit still has it. If it was pushed, change the password at once.

## 12. Snapshots and Checksums (SHA-1)

### Git saves snapshots

Older systems store a list of changes for each file. Git stores a **snapshot**: the state of all files at each commit. A file that did not change is not stored again, Git points to the version it already has.

(To save disk space, Git later compresses similar versions together. You do not notice this.)

### Every commit has a checksum

```text
commit e4b77dc9d0c8de4b992e42eb5a47e1a4baf2cf26
```

This is a **SHA-1 hash**: 160 bits, written as **40 hexadecimal characters** (`0-9`, `a-f`). Usually the first 7 are enough: `e4b77dc`.

The hash is calculated **from the content**:

- Same content always gives the same hash.
- One changed letter gives a completely different hash.
- So damaged or secretly changed data is noticed. `git fsck` checks the whole repository.

You can calculate it yourself. Git hashes the type, the size, a zero byte and the content:

```bash
echo "hello" > a.txt
git hash-object a.txt                   # ce013625030ba8dba906f756967f9e9ca394464a
printf 'blob 6\0hello\n' | sha1sum      # the same (Git Bash)
```

From PowerShell the first hash can be different, because PowerShell may save the file with other invisible characters.

**C++ comparison:** it is like hashing a string in competitive programming, only with 160 bits, so accidental collisions practically do not happen.

SHA-1 is not considered safe against planned attacks any more. Git uses a hardened version and also supports **SHA-256** (`git init --object-format=sha256`), with 64 characters. SHA-1 is still the default in the version tested here.

### What is inside a commit

```bash
git cat-file -p HEAD
```

```text
tree d4e01edf1e8aa72182ed9449e7d12b5e4df8b201
parent e4b77dc9d0c8de4b992e42eb5a47e1a4baf2cf26
author Navin <navin@example.com> 1797506166 +0530
committer Navin <navin@example.com> 1797506166 +0530

Add world
```

| Object | Holds |
|---|---|
| **blob** | Content of one file |
| **tree** | A folder: names and their blobs |
| **commit** | One tree, the parent commit, author, date, message |
| **tag** | A named, described version |

Each commit contains its **parent's hash**, so commits form a chain. Changing an old commit changes its hash, and the hash of every commit after it.

```text
e4b77dc  <--  1c39a80  <--  76770e9
 first         second        third
```

In graph terms, commits are nodes, each points to its parent, and together they make a DAG.

## 13. Looking at History: log, show, blame

| Command | Shows |
|---|---|
| `git log` | All commits: hash, author, date, message |
| `git log --oneline` | One line for each commit |
| `git log --oneline --graph --all` | A drawing of all branches |
| `git log -3` | The last 3 |
| `git log -p` | Also the changed lines |
| `git log --stat` | Also the changed files |
| `git log --author="Navin"` | Commits of one person |
| `git log --since="2 weeks ago"` | By date |
| `git log --grep="login"` | Search in messages |
| `git log -S "divide"` | Commits that added or removed this text |
| `git log -- App.java` | History of one file |
| `git show abc123` | One commit with its changes |
| `git show abc123:App.java` | A file **as it was** in that commit |
| **`git blame App.java`** | **Who last changed each line**, when and in which commit |
| `git shortlog -sn` | Number of commits for each person |

Press `q` to leave a long output, `Space` for the next page.

```text
*   4543b6a Merge branch 'feature'
|\
| * e1bb51a Add feature
* | 240c4e4 Fix on main
|/
* 6744932 Add login
* 60abe89 First commit
```

Read it from bottom to top. `*` is a commit and the lines show how branches split and join.

### Who wrote this, and why?

1. `git blame App.java` → find the line and its hash.
2. `git show <hash>` → read the message and the whole change.
3. On GitHub, open the file → **Blame**. From the commit you can reach its pull request and the discussion.

In VS Code, the **Timeline** view in the Explorer shows the history of the open file.

### Finding the commit that broke something

`git bisect` is **binary search** on commits:

```bash
git bisect start
git bisect bad              # the current version is broken
git bisect good abc123      # this old one worked
# Git opens a commit in the middle. Test it, then say good or bad. Repeat.
git bisect reset            # finished, go back
```

1000 commits need only about 10 tests.

## 14. HEAD

**HEAD** is where you are now. Usually it points to a branch, and the branch points to a commit:

```text
HEAD  ->  main  ->  1c39a80
```

These are only small text files:

```text
.git/HEAD              ref: refs/heads/main
.git/refs/heads/main   1c39a80896f1544b1f7600d368f478a561d2726f
```

When you commit, `main` moves to the new commit, and HEAD moves with it.

| Name | Meaning |
|---|---|
| `HEAD` | Current commit |
| `HEAD~1` | One commit before |
| `HEAD~3` | Three commits before |
| `HEAD^2` | Second parent of a merge commit |
| `HEAD@{1}` | Where HEAD was one step ago |

### Detached HEAD

If you open a commit directly, HEAD points to a **commit** and not to a branch:

```bash
git checkout abc123
```

You can look around safely. New commits made here belong to no branch and are easy to lose. To keep them, run `git switch -c new-branch`. To go back, run `git switch main`.

## 15. Branches

A **branch** is a separate line of work. You can build a feature while `main` keeps working.

A branch is only a **name that points to a commit**, so creating one takes no time and copies no files.

```text
          C---D        feature
         /
    A---B---E          main
```

| Command | What it does |
|---|---|
| `git branch` | List branches. `*` marks the current one |
| `git branch -a` | Also remote branches |
| `git branch -vv` | Also the last commit and the remote branch |
| `git branch login` | Create, but do not move to it |
| `git switch login` | Move to it |
| `git switch -c login` | Create and move |
| `git switch -` | Back to the previous branch |
| `git branch -m new-name` | Rename the current branch |
| `git branch -M main` | Rename, even if the name exists |
| `git branch -d login` | Delete, if it is merged |
| `git branch -D login` | Delete **even if not merged**. Work can be lost |
| `git branch --merged` | Which branches are already merged |

### checkout and switch

`git checkout` is old and does two different jobs. Git 2.23 (2019) added two clearer commands:

| Job | Old | New |
|---|---|---|
| Change branch | `git checkout login` | `git switch login` |
| Create and change | `git checkout -b login` | `git switch -c login` |
| Discard changes in a file | `git checkout -- App.java` | `git restore App.java` |
| Open an old commit | `git checkout abc123` | `git switch --detach abc123` |

Both work. Older tutorials use `checkout`.

### Switching with unsaved changes

If your changes would be overwritten, Git stops:

```text
error: Your local changes to the following files would be overwritten by checkout:
        color.txt
Please commit your changes or stash them before you switch branches.
```

Commit them, or put them aside with **stash**:

```bash
git stash                 # put changes aside
git switch login          # do the other work, come back
git stash pop             # bring them back
```

| Command | What it does |
|---|---|
| `git stash -u` | Also new (untracked) files |
| `git stash list` | Show all stashes |
| `git stash apply` | Bring back, but keep the stash |
| `git stash drop` | Delete one |

## 16. Merging

Go to the branch that should **receive** the changes, then merge the other one:

```bash
git switch main
git merge feature
```

### Fast-forward

`main` has no new commits since the branch was made. Git only moves the name `main` forward:

```text
before:  A---B (main)---C---D (feature)
after:   A---B---C---D (main, feature)
```

### Three-way merge

Both branches have new commits. Git compares both with their common ancestor and creates a **merge commit** with two parents:

```text
      C---D
     /     \
A---B---E---M   main
```

`git merge --no-ff feature` creates a merge commit even when fast-forward is possible. `git merge --squash feature` puts all its changes into one new commit, which you then commit yourself.

### Merge conflicts

Both branches changed the **same lines**, and Git cannot decide:

```text
CONFLICT (add/add): Merge conflict in color.txt
Automatic merge failed; fix conflicts and then commit the result.
```

The file then contains both versions:

```text
<<<<<<< HEAD
blue
=======
red
>>>>>>> red
```

| Part | Meaning |
|---|---|
| Between `<<<<<<< HEAD` and `=======` | Your current branch |
| Between `=======` and `>>>>>>> red` | The branch you are merging |

To solve it:

1. Open the file and write what it should be. **Remove all three marker lines.** VS Code has buttons for this, such as **Accept Current Change**.
2. `git add color.txt`
3. `git commit`

To give up and go back: `git merge --abort`.

A conflict is normal, not a mistake. Small commits and frequent pulls make conflicts smaller.

## 17. Rebase and Cherry-pick

**Rebase** moves your commits so that they start from the newest `main`:

```text
before:  A---B---E      main
              \
               C---D    feature

after:   A---B---E---C'---D'    feature
```

```bash
git switch feature
git rebase main
```

| | Merge | Rebase |
|---|---|---|
| History | Real, with branches | One straight line |
| Old commits | Stay the same | Are **copied with new hashes** |
| Safe on shared branches | Yes | **No** |

**Rule: do not rebase commits that other people already use.** Rebase only your own branch.

During a conflict: fix the file, `git add` it, then `git rebase --continue`. To give up: `git rebase --abort`.

`git rebase -i HEAD~3` lets you reorder, join (`squash`) or rename your last 3 commits.

**Cherry-pick** copies one commit to the current branch: `git cherry-pick abc123`. Use it, for example, to bring a single bug fix to an older version.

## 18. Undoing Things

| You want to | Command |
|---|---|
| Discard changes in a file | `git restore App.java` (cannot be undone) |
| Unstage a file, keep the changes | `git restore --staged App.java` |
| Get a file from an old commit | `git restore --source=abc123 App.java` |
| Fix the last commit | `git commit --amend` |
| Undo the last commit, keep changes staged | `git reset --soft HEAD~1` |
| Undo the last commit, keep changes unstaged | `git reset HEAD~1` |
| Undo the last commit **and delete the changes** | `git reset --hard HEAD~1` |
| Undo a commit that is **already pushed** | `git revert abc123` |

### reset and revert

| `git reset` | Moves branch | Staging area | Working files |
|---|---|---|---|
| `--soft` | Yes | Kept | Kept |
| `--mixed` (default) | Yes | Cleared | Kept |
| `--hard` | Yes | Cleared | **Overwritten** |

`git revert` does not remove anything. It adds a **new commit** that does the opposite. So it is safe on shared branches.

### reflog: the safety net

Git remembers where HEAD was, even after `reset --hard`:

```bash
git reflog
```

```text
77e67c8 HEAD@{0}: reset: moving to HEAD~1
5832267 HEAD@{1}: commit: T1
```

The lost commit is `5832267`. `git reset --hard 5832267` brings it back. Entries are kept for at least 30 days by default, only on your computer. Changes that were **never committed** are not in there.

## 19. Remote Repositories

A **remote** is a copy of the repository somewhere else, usually on GitHub. `origin` is the usual name for it.

### Creating one on GitHub

1. On <https://github.com> click **+** → **New repository**.
2. Enter a name and choose Public or Private.
3. If you already have code on your computer, do **not** add a README, so the repository stays empty.
4. Connect and push:

```bash
git init
git add .
git commit -m "First commit"
git branch -M main
git remote add origin https://github.com/<user>/<repo>.git
git push -u origin main
```

| Part | Meaning |
|---|---|
| `git branch -M main` | Name the branch `main`, the name GitHub uses. Your Git may start with `master` |
| `git remote add origin <url>` | Save the address under the name `origin` |
| `git push -u origin main` | Upload `main`. `-u` (`--set-upstream`) connects it to `origin/main`, so later `git push` is enough |

To get an existing repository:

```bash
git clone https://github.com/<user>/<repo>.git
```

`clone` downloads the whole history and sets up `origin` for you. You do not need `git init`.

### Commands for remotes

| Command | What it does |
|---|---|
| `git remote -v` | Show remotes and addresses |
| `git remote set-url origin <url>` | Change the address |
| `git remote remove origin` | Remove the connection, not the repository |
| `git push` | Upload commits |
| `git push origin --delete login` | Delete a branch on GitHub |
| `git fetch` | Download news, but do **not** change your files |
| `git fetch --prune` | Also forget branches that were deleted there |
| `git pull` | `fetch` + `merge` |
| `git pull --rebase` | `fetch` + `rebase` |

### fetch and pull

After `git fetch`, the news is in `origin/main`. You can look first:

```bash
git fetch
git log main..origin/main      # what is new there?
git merge origin/main          # take it
```

### "rejected ... fetch first"

Somebody pushed before you. Run `git pull`, solve conflicts if there are any, then `git push`.

**Do not answer this with `git push --force`.** It deletes the other person's commits on GitHub. After rebasing **your own** branch, use `git push --force-with-lease`, which stops if somebody else pushed in between.

## 20. SSH Keys

GitHub must know who is pushing. Account passwords have not worked for Git since August 2021. There are two ways:

| | HTTPS | SSH |
|---|---|---|
| Address | `https://github.com/<user>/<repo>.git` | `git@github.com:<user>/<repo>.git` |
| Login | Browser login or a token | Key pair |
| Setup | None on Windows: Git Credential Manager opens the browser | Once for each computer |

### What a key pair is

| File | Name | Who may see it |
|---|---|---|
| `id_ed25519.pub` | **Public key**, like a lock | Everyone. You give it to GitHub |
| `id_ed25519` | **Private key**, like the key to that lock | **Only you. Never share it** |

GitHub sends a challenge, your computer signs it with the private key, and GitHub checks the signature with your public key. The private key **never leaves your computer**, so it is safer than a password.

The same idea is used to connect to AWS servers (the `.pem` file in the Maven notes).

### Setting it up

**1. Create the keys:**

```bash
ssh-keygen -t ed25519 -C "you@example.com"
```

`-t` is the type and `-C` is a comment to recognise the key. Press Enter to accept the default file. If it says the file **already exists**, answer `n`, or you overwrite your old key. A **passphrase** protects the key if somebody steals the file.

**2. Show the public key:**

| Linux, Git Bash, PowerShell | Command Prompt |
|---|---|
| `cat ~/.ssh/id_ed25519.pub` | `type %USERPROFILE%\.ssh\id_ed25519.pub` |

**3. Add it to GitHub:** Settings → **SSH and GPG keys** → **New SSH key**, paste and save.

**4. Test:**

```bash
ssh -T git@github.com
```

The first time, it asks whether you trust the server. Compare the fingerprint with the one GitHub publishes (`SHA256:+DiY3wvvV6TuJJhbpZisF/zLDA0zPMSvHdkr4UvCOqU` for ED25519), then type `yes`. The answer `Hi <user>! You've successfully authenticated` means it works.

**5. Use it** for an existing repository:

```bash
git remote set-url origin git@github.com:<user>/<repo>.git
```

## 21. Tags

A **tag** is a fixed name for one commit, usually a release:

| Command | What it does |
|---|---|
| `git tag` | List tags |
| `git tag v1.0` | Simple tag |
| `git tag -a v1.0 -m "Release 1.0"` | Annotated tag, with author, date and message. Better for releases |
| `git push origin v1.0` | Upload one tag. `git push` alone does not |
| `git push origin --tags` | Upload all tags |
| `git tag -d v1.0` | Delete it locally |

A branch moves with every commit, a tag does not. Version numbers often follow `MAJOR.MINOR.PATCH`, as in Maven.

## 22. Working in a Team: Pull Requests

A **pull request (PR)** asks: "please review my branch and merge it". It belongs to GitHub, not to Git.

```bash
git switch main
git pull                              # 1. start from the newest code
git switch -c feature/login           # 2. new branch
# 3. work, then
git add .
git commit -m "Add login page"
git push -u origin feature/login      # 4. upload the branch
```

5. On GitHub click **Compare & pull request**, describe it and create it.
6. Others review it. Make changes, commit and push again. The PR updates itself.
7. After the merge, clean up:

```bash
git switch main
git pull
git branch -d feature/login
```

If the PR was squashed or rebased on GitHub, `-d` may say the branch is not merged. Check that the PR was really merged, then use `-D`.

| Merge button on GitHub | Result |
|---|---|
| Create a merge commit | Keeps all commits and adds a merge commit |
| Squash and merge | All commits become one |
| Rebase and merge | Commits are copied to the end, without a merge commit |

Many teams protect `main`, so that code can enter only through a reviewed PR.

## 23. Contributing to Other Projects (such as VS Code)

You cannot push to `microsoft/vscode`. So you make your own copy on GitHub, called a **fork**.

```text
 microsoft/vscode  ---fork--->  <you>/vscode
    (upstream)                     (origin)
        ^                             |  ^
        |                       clone |  | push
        |                             v  |
        +------ pull request ---  your computer
```

| | Clone | Fork |
|---|---|---|
| What | A copy on your **computer** | A copy on **GitHub**, in your account |
| Made by | Git | GitHub |

### Steps

**1. Read the rules.** Look for `CONTRIBUTING.md`. Then choose an issue. Labels such as `good first issue` and `help wanted` are for new people. Write in the issue that you are working on it.

**2. Fork** on GitHub (button at the top right), then:

```bash
git clone https://github.com/<you>/vscode.git
cd vscode
git remote add upstream https://github.com/microsoft/vscode.git
git remote -v
```

`origin` is your fork and `upstream` is the original.

For a large project, `git clone --filter=blob:none <url>` is faster, because it downloads old file contents only when needed.

**3. Make a branch, change, test, commit, push:**

```bash
git switch -c fix-typo
git add .
git commit -m "Fix typo in settings description"
git push -u origin fix-typo
```

**4. Open the pull request** from your fork to the original. Explain what and why. `Fixes #123` connects it to the issue and closes the issue when the PR is merged.

**5. Answer the review.** Automatic checks (CI) build and test your change. Push more commits to the same branch.

**6. Stay up to date:**

```bash
git switch main
git fetch upstream
git merge upstream/main
git push                              # update your fork
git switch fix-typo
git rebase main
git push --force-with-lease           # only your own branch
```

### VS Code's own rules

From its [guide](https://github.com/microsoft/vscode/wiki/How-to-Contribute), checked in December 2026:

- Work on a branch in your own fork.
- Sign the **CLA** (Contributor License Agreement) once. A bot asks you in your first PR.
- One pull request for one issue, linked to it, with small changes.
- Choose issues labelled `help-wanted` or `bug`. Ask first if the issue has neither.
- Do not only change formatting. PRs that fix spelling only inside source code are not recommended.
- Clone into a path **without spaces**. The guide also explains the tools you need to build it.

VS Code is very large. Start with a small project or with documentation. The steps are the same everywhere.

## 24. What the Options Mean

The same letter can mean different things in different commands.

| Option | Used with | Meaning |
|---|---|---|
| `-m` | `commit`, `tag`, `merge` | **M**essage |
| `-m` | `branch` | Rename (**m**ove) |
| `-M` | `branch` | Rename by force |
| `-M` | `diff`, `log`, `show` | Detect renamed files |
| `-a` | `commit` | Stage **a**ll tracked files first |
| `-a` | `branch` | Show **a**ll, also remote |
| `-a` | `tag` | **A**nnotated |
| `-A` | `add` | **A**ll changes |
| `-u` | `push` | Set the **u**pstream branch |
| `-u` | `add` | Only tracked files (**u**pdate) |
| `-u` | `stash` | Also **u**ntracked files |
| `-d`, `-D` | `branch` | Delete, delete by force |
| `-c` | `switch` | **C**reate |
| `-b` | `checkout` | Create a **b**ranch |
| `-p` | `add`, `log` | **P**atch: show or choose the changed lines |
| `-s` | `status` | **S**hort |
| `-v` | `remote`, `branch` | **V**erbose: more details |
| `-f` | `push`, `clean`, `rm` | **F**orce |
| `-n` | `clean` | Only show, do nothing (`--dry-run`) |
| `-i` | `rebase` | **I**nteractive |
| `--cached` | `rm` | Only from the staging area, keep the file |
| `--cached` | `diff` | Same as `--staged` |
| `--global` | `config` | For all your repositories |
| `--` | Many | After this come file names |

One dash is for single letters, and they can be joined: `-am` is `-a -m`. Two dashes are for words: `--oneline`.

## 25. Solving Git Problems

| Message | Reason and fix |
|---|---|
| `not a git repository` | Wrong folder, or `git init` is missing |
| `Please tell me who you are` | Set `user.name` and `user.email` |
| `nothing to commit, working tree clean` | Everything is saved already |
| `no changes added to commit` | `git add` is missing |
| `src refspec main does not match any` | No commit yet, or the branch has another name. See `git branch` |
| `remote origin already exists` | Use `git remote set-url origin <url>` |
| `has no upstream branch` | `git push -u origin <branch>` |
| `rejected ... fetch first` | `git pull`, then `git push` |
| `Need to specify how to reconcile divergent branches` | `git pull --no-rebase` (merge) or `git pull --rebase` |
| `refusing to merge unrelated histories` | GitHub's repository started with its own README. Once: `git pull origin main --allow-unrelated-histories` |
| `Permission denied (publickey)` | The SSH key is not on GitHub |
| `LF will be replaced by CRLF` | Only a warning: Windows and Linux end lines differently |
| A strange editor opened | It is Vim: `Esc`, `:wq`, Enter |

### Your daily work

```bash
git pull
git switch -c my-change
# edit
git status
git diff
git add .
git commit -m "Describe the change"
git push -u origin my-change
```

## Quick Revision

| Term | One line |
|---|---|
| VCS | Records versions of a project |
| CVCS / DVCS | History on one server / on every computer |
| Git / GitHub | Program for versions / website that stores repositories |
| Repository | Project with its history, in `.git` |
| Working directory | Files you edit |
| Staging area | What goes into the next commit |
| Commit | Saved snapshot with author, date, message and hash |
| SHA-1 | 40 hex characters calculated from the content |
| blob / tree / commit | File content / folder / snapshot with its parent |
| HEAD | Where you are now |
| Detached HEAD | HEAD points to a commit, not to a branch |
| Branch | Movable name for a commit |
| `switch` / `restore` | Change branch / get files back, both split from `checkout` |
| Fast-forward | Merge that only moves the branch forward |
| Merge commit | Commit with two parents |
| Conflict | Same lines changed in both branches |
| Rebase | Copies your commits onto a new start |
| Stash | Puts unfinished changes aside |
| `reset` / `revert` | Moves the branch back / adds an opposite commit |
| `reflog` | Where HEAD was, helps to find lost commits |
| `blame` | Who last changed each line |
| Remote / `origin` | Copy elsewhere / its usual name |
| `fetch` / `pull` | Download only / download and merge |
| SSH key | Private key stays with you, public key goes to GitHub |
| Fork | Your copy of a repository on GitHub |
| `upstream` | The original repository of a fork |
| Pull request | Request to review and merge a branch |
| Tag | Fixed name for a commit, such as `v1.0` |

## Check Yourself

1. What is the main problem of a centralized system?
2. What is the difference between Git and GitHub?
3. Who created Git, and why?
4. What does `--global` mean in `git config`?
5. Name the three areas a change passes through.
6. `git status -s` shows `MM App.java`. What does that mean?
7. Does `git commit -am` save a new file?
8. What is the difference between `git rm` and `git rm --cached`?
9. You added `app.log` to `.gitignore`, but Git still tracks it. Why?
10. How long is a SHA-1 hash, and what is it calculated from?
11. Why does changing an old commit change all later hashes?
12. How do you find out who wrote a line?
13. What is HEAD?
14. What is the new command for `git checkout -b login`?
15. When is a merge a fast-forward?
16. What are the steps to solve a conflict?
17. When should you not rebase?
18. Which command safely undoes a commit that is already pushed?
19. You ran `git reset --hard` by mistake. How can you get the commit back?
20. What is the difference between `fetch` and `pull`?
21. What does `-u` do in `git push -u origin main`?
22. Which SSH key do you give to GitHub?
23. What is the difference between a clone and a fork?
24. What are `origin` and `upstream` in a forked project?
25. How many tests does `git bisect` need for about 1000 commits?

<details>
<summary>Answers</summary>

1. Everything depends on one server. Without it, nobody can commit, and the history can be lost.
2. Git is the program that makes versions. GitHub is a website that stores and shares repositories.
3. Linus Torvalds in 2005, because the Linux developers could no longer use BitKeeper for free.
4. The setting applies to all your repositories on this computer.
5. Working directory, staging area, repository.
6. It was staged, then changed again. The second change is not staged.
7. No, only tracked files. New files need `git add`.
8. `git rm` deletes the file. `--cached` only stops tracking it and keeps the file.
9. `.gitignore` works only for untracked files. Run `git rm --cached app.log` and commit.
10. 40 hexadecimal characters, calculated from the content.
11. Each commit contains the hash of its parent.
12. `git blame <file>`, then `git show <hash>`.
13. A pointer to where you are now, usually the current branch.
14. `git switch -c login`.
15. When the receiving branch has no new commits since the other branch was made.
16. Edit the file and remove the markers, `git add`, `git commit`.
17. When other people already use those commits.
18. `git revert`.
19. Find its hash with `git reflog`, then `git reset --hard <hash>`.
20. `fetch` only downloads. `pull` also merges into your branch.
21. It connects your branch to `origin/main`, so `git push` and `git pull` work without more words.
22. The public one, ending in `.pub`.
23. A clone is on your computer. A fork is a copy on GitHub in your account.
24. `origin` is your fork, `upstream` is the original project.
25. About 10, because it is binary search.

</details>
