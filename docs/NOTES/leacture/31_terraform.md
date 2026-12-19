# Terraform

- **Video:** [starts at 60:13:33](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=216813s)
- **Lecturer's material:** there is no code repo. The lecturer's DevOps course notes contain three Terraform lectures:
  - [`21_…terraform1.md`](https://github.com/hacker123shiva/DevOps-with-AWS/blob/main/markdown_notes/21_lect_05_Apr_2025_terraform1.md): install, EC2, keys, user data, variables, outputs, S3, IAM;
  - [`22_…terraform2.md`](https://github.com/hacker123shiva/DevOps-with-AWS/blob/main/markdown_notes/22_lect_06_Apr_2025_terraform2.md): modules, Windows setup, taint, state/lock files, commands;
  - [`23_…terraform3.md`](https://github.com/hacker123shiva/DevOps-with-AWS/blob/main/markdown_notes/23_lect_12_Apr_2025_terraform3.md): workspaces, recap.

  A partial copy is in [navinreddy20/devops-notes](https://github.com/navinreddy20/devops-notes).
- **How these notes were made:** written from those notes and the official docs ([developer.hashicorp.com/terraform](https://developer.hashicorp.com/terraform), [AWS provider docs](https://registry.terraform.io/providers/hashicorp/aws/latest/docs)). The code was **reviewed, not run**: it would create paid AWS resources.
  - Bugs in the lecturer's examples are fixed inline and listed in §20.
  - Versions checked in December 2026: **Terraform 1.17.3**, **hashicorp/aws provider 6.75.0**, OpenTofu 1.13.12.

Part 23 created AWS resources by clicking in the console. Terraform creates the same resources **from code**.

---

## 1. Infrastructure as Code (IaC)

Clicking in the AWS console is fine once. For 3 environments (dev/qa/prod), each with VMs, security groups, databases and buckets, it becomes:
- slow;
- error-prone ("did we open port 8080 in prod too?");
- undocumented (nobody knows who changed what);
- impossible to rebuild quickly after a disaster.

**IaC** = describe the infrastructure in text files, keep them in **Git**, review them in pull requests, and let a tool create or change the real resources.

| Benefit | How |
|---|---|
| Repeatable | same code → identical dev/qa/prod |
| Versioned | Git history: who changed what, when; roll back |
| Reviewable | `terraform plan` output in a PR |
| Fast | create/destroy whole environments in minutes |
| Documented | the code *is* the documentation |

**Declarative vs imperative:**
- **Declarative** (Terraform): you say **what** should exist ("one t3.micro with this tag"). Terraform works out **how**: create, update or delete.
- **Imperative** (scripts, AWS CLI): you write each step, and running it twice creates two VMs.

| Tool | Scope | Language | State |
|---|---|---|---|
| **Terraform / OpenTofu** | any cloud + SaaS (thousands of providers) | HCL | own state file |
| AWS CloudFormation / CDK | AWS only | YAML/JSON / TS, Java… | managed by AWS |
| Pulumi | multi-cloud | Java, TS, Python, Go | own state |
| Ansible (part 29) | mainly *configuration inside* servers | YAML | none (checks live) |

---

## 2. What Terraform is

- An open-source IaC tool by **HashiCorp** (Mitchell Hashimoto, Armon Dadgar), first released in **2014**, written in Go.
- Configuration is written in **HCL** (HashiCorp Configuration Language), in `.tf` files.
- **Providers** are plugins that talk to APIs: AWS, Azure, GCP, Kubernetes, GitHub, Docker, Datadog… They are downloaded from the [Terraform Registry](https://registry.terraform.io).
- **Licence:**
  - Since **August 2023** (Terraform 1.6) new versions use the **Business Source License (BSL)**, not MPL. You may use it freely, including at work, but not to build a competing hosted product.
  - The community fork **OpenTofu** (Linux Foundation) stays open source and is mostly a drop-in replacement (`tofu init/plan/apply`).
  - **IBM** acquired HashiCorp in 2025.

---

## 3. Installing Terraform

**Amazon Linux / RHEL (lecture):**
```bash
sudo yum install -y yum-utils shadow-utils
sudo yum-config-manager --add-repo https://rpm.releases.hashicorp.com/AmazonLinux/hashicorp.repo
sudo yum -y install terraform
terraform -v                 # Terraform v1.x.y on linux_amd64
```
**Ubuntu:** add HashiCorp's apt repo ([install guide](https://developer.hashicorp.com/terraform/install)), then `sudo apt install terraform`.

**Windows** (lecture): download the `.zip`, extract `terraform.exe`, add its folder to the **Path** environment variable. Or use a package manager:

Command Prompt / PowerShell:
```
winget install HashiCorp.Terraform
terraform -version
```
Chocolatey: `choco install terraform`. macOS: `brew tap hashicorp/tap && brew install hashicorp/tap/terraform`.

**Editor:** VS Code with the **HashiCorp Terraform** extension (syntax, completion, `fmt` on save).

---

## 4. AWS credentials: never in code

The lecture's first example puts keys in the provider block:
```hcl
provider "aws" {
  region     = "ap-south-1"
  access_key = "<ACCESS_KEY>"     # ✗ never do this: .tf files end up in Git
  secret_key = "<SECRET_KEY>"
}
```
**Better** (lecture step 2): environment variables, which the AWS provider reads automatically:

Linux/macOS:
```bash
export AWS_ACCESS_KEY_ID="AKIA..."
export AWS_SECRET_ACCESS_KEY="..."
export AWS_REGION="ap-south-1"
```
Command Prompt:
```bat
set AWS_ACCESS_KEY_ID=AKIA...
set AWS_SECRET_ACCESS_KEY=...
```
PowerShell:
```powershell
$env:AWS_ACCESS_KEY_ID = "AKIA..."
$env:AWS_SECRET_ACCESS_KEY = "..."
```
**Best:**
- `aws configure` (AWS CLI) writes `~/.aws/credentials`; pick a profile with `AWS_PROFILE=dev`.
- **IAM Identity Center (SSO)** gives short-lived credentials.
- On EC2, Jenkins agents or CI, use an **IAM role**: no keys at all.

Give the Terraform user **least privilege**, not AdministratorAccess, and never commit keys. GitHub secret scanning and AWS will flag leaked keys, but bots find them within minutes.

---

## 5. HCL building blocks

```hcl
terraform {                                   # settings: versions, backend
  required_version = ">= 1.6"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"                      # any 6.x, not 7.0
    }
  }
}

provider "aws" {                              # PROVIDER: which API + config
  region = var.region
}

resource "aws_instance" "linux_vm" {          # RESOURCE "<type>" "<local name>"
  ami           = data.aws_ami.al2023.id
  instance_type = var.instance_type
  tags = { Name = "Telusko-Linux_VM" }
}

data "aws_ami" "al2023" {                     # DATA SOURCE: read existing things
  most_recent = true
  owners      = ["amazon"]
  filter {
    name   = "name"
    values = ["al2023-ami-*-x86_64"]
  }
}

variable "instance_type" {                    # INPUT VARIABLE
  type    = string
  default = "t3.micro"
}

locals {                                      # LOCAL VALUES (named expressions)
  common_tags = { Project = "telusko", Env = terraform.workspace }
}

output "public_ip" {                          # OUTPUT
  value = aws_instance.linux_vm.public_ip
}
```

| Block | Purpose | Reference syntax |
|---|---|---|
| `resource` | something Terraform creates and manages | `aws_instance.linux_vm.public_ip` |
| `data` | look up something existing (AMI, VPC, secret) | `data.aws_ami.al2023.id` |
| `variable` | input | `var.instance_type` |
| `locals` | computed helper values | `local.common_tags` |
| `output` | values printed after apply / used by other modules | `module.my_ec2.public_ip` |
| `module` | reuse a folder of `.tf` files | `module.<name>.<output>` |
| `provider` | API configuration | — |
| `terraform` | versions, backend | — |

- Terraform loads **all `.tf` files in the directory** together. File names (`main.tf`, `vars.tf`, `provider.tf`, `output.tf`) are only a convention.
- **Resource names** (`linux_vm`) are local labels used in references. Use `snake_case`. A hyphen (`linux-vm`) is legal but easy to mistype; see the lecture bug in §8.
- **Types:**
  - `string`, `number`, `bool`;
  - `list(string)`, `map(string)`;
  - `object({ … })`, `set(…)`, `any`.
- Interpolation: `"web-${var.env}"`.
- Built-in functions: `file()`, `templatefile()`, `length()`, `lookup()`, `join()`, `cidrsubnet()` …
- Try expressions in `terraform console`.

**C++/Java analogy:**
- `variable`s are function parameters, `output`s are return values, and a `module` is a function you call with arguments.
- `resource` blocks are like declaring objects whose constructor/destructor (create/destroy) Terraform calls for you.

---

## 6. The workflow: init → plan → apply → destroy

```bash
terraform init        # download providers (+modules), set up the backend; creates .terraform/ and .terraform.lock.hcl
terraform fmt         # format files (fmt -check in CI)
terraform validate    # check syntax and references (no API calls)
terraform plan        # show what WOULD change: + create, ~ update in place, -/+ replace, - destroy
terraform apply       # show the plan again, ask "yes", then make the changes
terraform apply --auto-approve      # no prompt (CI; careful)
terraform output      # print outputs (terraform output -raw public_ip)
terraform show        # human-readable state
terraform destroy     # delete everything in this configuration (asks "yes")
```
Plan output (shape):
```
  # aws_instance.linux_vm will be created
  + resource "aws_instance" "linux_vm" {
      + ami           = "ami-0abc..."
      + instance_type = "t3.micro"
      + public_ip     = (known after apply)
      ...
    }
Plan: 1 to add, 0 to change, 0 to destroy.
```
- **Save and apply exactly that plan** (used in CI): `terraform plan -out=tfplan`, then `terraform apply tfplan`.
- **What Terraform does on apply:**
  1. reads the configuration and the **state**;
  2. **refreshes** the real resources via the API;
  3. computes the diff;
  4. calls the AWS API in **dependency order**: resources that reference others wait for them, and independent ones run in parallel (10 at a time by default).
- **Some changes force replacement** (`-/+`), e.g. changing an instance's AMI destroys the old VM and creates a new one. Always read the plan.
- **Cost warning:** everything you `apply` exists and costs money until you `destroy` it.

---

## 7. The lecturer's EC2 examples (fixed)

**7.1 First EC2:**
```hcl
provider "aws" {
  region = "ap-south-1"                       # Mumbai; credentials from env vars (§4)
}

resource "aws_instance" "linux_vm" {
  ami                    = "ami-xxxxxxxxxxxxxxxxx"   # lecture: ami-002f6e91abffe6b96 (see note)
  instance_type          = "t2.micro"
  key_name               = "terraform"               # an EXISTING key pair in that region
  vpc_security_group_ids = [aws_security_group.web.id]   # lecture: security_groups = ["default"]
  tags = {
    Name = "Telusko-Linux_VM"
  }
}
```
- **AMI IDs are per region and change** when Amazon publishes new images. A copied ID gives `InvalidAMIID.NotFound` in another region or once it's deregistered. Use the `data "aws_ami"` lookup (§5), or the SSM parameter:
  ```hcl
  data "aws_ssm_parameter" "al2023" {
    name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64"
  }
  # ami = data.aws_ssm_parameter.al2023.value
  ```
- **`security_groups = ["default"]`** refers to groups **by name** and only works in the default VPC. Changing it later **replaces** the instance. Use `vpc_security_group_ids` with IDs.
- **`key_name = "terraform"`** must already exist (created in the console), or be managed with `aws_key_pair` from your public key:
  ```hcl
  resource "aws_key_pair" "tf" {
    key_name   = "terraform"
    public_key = file("~/.ssh/id_ed25519.pub")
  }
  ```
- **Free-tier-eligible types** (t2.micro / t3.micro) depend on the region and account. Check before choosing.

**7.2 A security group as code.** The lecture used the console's "default" group:
```hcl
variable "my_ip" { type = string }            # e.g. "203.0.113.7/32"

resource "aws_security_group" "web" {
  name        = "telusko-web"
  description = "SSH from me, HTTP from anywhere"

  ingress {
    from_port   = 22
    to_port     = 22
    protocol    = "tcp"
    cidr_blocks = [var.my_ip]
  }
  ingress {
    from_port   = 80
    to_port     = 80
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }
  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}
```
Newer AWS provider versions also offer separate `aws_vpc_security_group_ingress_rule` / `egress_rule` resources, which the docs now recommend over inline blocks.

**7.3 EC2 with user data (a bootstrap script).** `installHttpd.sh`:
```bash
#!/bin/bash
# user data already runs as ROOT, once, at first boot — the lecture's "sudo su" is not needed
dnf install -y httpd                      # yum works too on Amazon Linux
echo "<h1> Welcome to Telusko WebServer </h1>" > /var/www/html/index.html
systemctl enable --now httpd              # lecture: "service httpd start" (no start after reboot)
```
```hcl
resource "aws_instance" "linux_vm" {
  ami                    = data.aws_ami.al2023.id
  instance_type          = "t2.micro"
  key_name               = "terraform"
  vpc_security_group_ids = [aws_security_group.web.id]
  user_data              = file("${path.module}/installHttpd.sh")
  user_data_replace_on_change = true      # changing the script → new instance (otherwise it never re-runs)
  tags = { Name = "DevOps-Linux_VM" }
}
```
- The **`sudo su` problem:** in a non-interactive boot script, `sudo su` starts a new root shell that has no commands to read and exits. The rest still runs in the original shell, which is already root. So the line is useless, and in other contexts confusing.
- User data runs **only at first boot**. Debug it on the instance with `/var/log/cloud-init-output.log`.
- **`templatefile()`** passes variables into the script: `user_data = templatefile("init.sh.tftpl", { port = 8080 })`.

---

## 8. Variables and outputs

**`vars.tf`** (lecture):
```hcl
variable "ami" {
  description = "Amazon vm image value"
  type        = string
  default     = "ami-xxxxxxxxxxxxxxxxx"
}
variable "instance_type" {
  description = "Represents the type of instance"
  type        = string
  default     = "t2.micro"
  validation {                                  # extra: reject bad input early
    condition     = can(regex("^t[23]\\.", var.instance_type))
    error_message = "Only t2/t3 types allowed in this lab."
  }
}
```
**`main.tf`:**
```hcl
resource "aws_instance" "linux_vm" {
  ami           = var.ami
  instance_type = var.instance_type
  key_name      = "terraform"
  tags = { Name = "var-Linux_VM" }
}
```
**`output.tf`:**
```hcl
output "ec2_vm_info" {
  value = aws_instance.linux_vm            # the whole object (very long)
}
output "ec2_vm_public_ip" {
  value = aws_instance.linux_vm.public_ip
}
```
**Lecture bug:** the lecture's `main.tf` names the resource `"linux-vm"` (hyphen), but `output.tf` references `aws_instance.linux_vm` (underscore). `terraform validate`/`plan` would fail with:
```
Error: Reference to undeclared resource
  A managed resource "aws_instance" "linux_vm" has not been declared in the root module.
```
Names must match exactly. Use `linux_vm` everywhere.

**Ways to set variables** (later ones win):
1. `default` in the `variable` block;
2. environment variable **`TF_VAR_instance_type=t3.micro`**;
3. `terraform.tfvars` / `*.auto.tfvars` (loaded automatically);
4. `-var-file=dev.tfvars`;
5. `-var 'instance_type=t3.micro'` on the command line.

If a variable has no default and no value, `plan` asks for it interactively.

**`dev.tfvars`:**
```hcl
instance_type = "t2.micro"
ami           = "ami-xxxxxxxxxxxxxxxxx"
```
**Secrets:**
- `variable "db_password" { type = string, sensitive = true }` hides the value in plan output.
- But it is **still stored in plain text in the state** (§10).
- Better: read secrets from AWS Secrets Manager / SSM, or let RDS manage the password (`manage_master_user_password = true`).

---

## 9. S3 and IAM examples (lecture, updated)

**S3 bucket.** The lecture uses the old inline style:
```hcl
resource "aws_s3_bucket" "telusko_bucket" {
  bucket = "telusko4343"
  acl    = "private"                 # ✗ deprecated since AWS provider v4
  versioning { enabled = true }      # ✗ deprecated since AWS provider v4
}
```
Current style: one resource per concern.
```hcl
resource "aws_s3_bucket" "telusko_bucket" {
  bucket = "telusko-${random_id.suffix.hex}"     # bucket names are GLOBALLY unique across all AWS accounts
}

resource "random_id" "suffix" { byte_length = 4 } # hashicorp/random provider

resource "aws_s3_bucket_versioning" "telusko" {
  bucket = aws_s3_bucket.telusko_bucket.id
  versioning_configuration { status = "Enabled" }
}

resource "aws_s3_bucket_public_access_block" "telusko" {
  bucket                  = aws_s3_bucket.telusko_bucket.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}
```
- New buckets have **ACLs disabled** by default ("bucket owner enforced", since April 2023), so you normally don't set any ACL. Buckets are private unless a policy makes them public.
- A fixed name like `telusko4343` fails with `BucketAlreadyExists` if anyone in the world already has it.
- `terraform destroy` fails on a **non-empty** bucket unless `force_destroy = true` is set.

**IAM user** (lecture):
```hcl
resource "aws_iam_user" "example_user" {
  name = "my-example-user"
}
resource "aws_iam_user_policy_attachment" "example_user_policy" {
  user       = aws_iam_user.example_user.name
  policy_arn = "arn:aws:iam::aws:policy/AdministratorAccess"   # ⚠ full admin: only for demos
}
```
In real projects attach the narrowest policy (e.g. `AmazonS3ReadOnlyAccess`, or a custom JSON policy via `aws_iam_policy`). Prefer **roles** for machines over IAM users with keys.

**RDS** (the lecture's "next step" suggestion), e.g. PostgreSQL for the Spring Boot apps from parts 23/26:
```hcl
resource "aws_db_instance" "quizdb" {
  identifier                  = "quizdb"
  engine                      = "postgres"
  instance_class              = "db.t3.micro"
  allocated_storage           = 20
  db_name                     = "quizdb"
  username                    = "quizadmin"
  manage_master_user_password = true           # password generated + stored in Secrets Manager
  vpc_security_group_ids      = [aws_security_group.db.id]   # allow 5432 only from the app's SG
  skip_final_snapshot         = true           # lab only
  publicly_accessible         = false
}
output "db_endpoint" { value = aws_db_instance.quizdb.address }
```
The app then gets `SPRING_DATASOURCE_URL=jdbc:postgresql://<db_endpoint>:5432/quizdb`.

---

## 10. State, the lock file, and remote backends

**State (`terraform.tfstate`):**
- A JSON file mapping your code to **real resource IDs** (`aws_instance.linux_vm` → `i-0abc…`) and their attributes.
- Without it Terraform wouldn't know what it created: a new `apply` would create duplicates, and `destroy` wouldn't know what to delete.
- **It contains secrets in plain text** (passwords, private IPs, sometimes keys). **Never commit it to Git**; add `*.tfstate*` and `.terraform/` to `.gitignore`.
- **One state per environment / stack.**
- **Don't edit it by hand.** Use `terraform state list`, `state show <addr>`, `state mv`, `state rm`, or `moved {}` / `removed {}` blocks.

**`.terraform.lock.hcl`** (the lecture's "lock file"):
- The **dependency lock file**. It records the exact provider versions and checksums that `init` picked, so everyone and CI use the same provider build.
- **Commit it.** Update it with `terraform init -upgrade`.
- It is **not** the same as **state locking**.

**State locking** prevents two people or pipelines from running `apply` on the same state at the same time (which would corrupt it).
- The local state file is fine for learning only.
- Teams use a **remote backend**:
```hcl
terraform {
  backend "s3" {
    bucket       = "mycompany-tf-state"          # versioned, encrypted, private bucket (created beforehand)
    key          = "quiz-app/dev/terraform.tfstate"
    region       = "ap-south-1"
    encrypt      = true
    use_lockfile = true                          # S3-native locking (Terraform ≥ 1.10); older setups used a DynamoDB table
  }
}
```
After adding or changing a backend, run `terraform init` (it offers to migrate existing state). HCP Terraform (Terraform Cloud) is HashiCorp's hosted alternative: state, locking, runs, policies.

**Drift.** If someone changes a resource in the console, the next `plan` shows the difference, and `apply` puts it back to what the code says. `terraform plan -refresh-only` shows drift without changing anything.

---

## 11. Modules

A **module** is a folder of `.tf` files (lecture: "even a directory with a single `.tf` file is a module").
- **Root module:** where you run `terraform` commands.
- **Child modules:** reusable folders called from it.

The lecturer's project:
```
05-terraform-modules-project/
├── provider.tf
├── main.tf          # calls the modules
├── output.tf        # re-exports module outputs
└── modules/
    ├── ec2/  { input.tf, main.tf, output.tf }
    └── s3/   { input.tf, main.tf, output.tf }
```
**`modules/ec2/input.tf`:**
```hcl
variable "ami" {
  description = "Amazon VM Image"
  type        = string                     # no default → REQUIRED argument
}
variable "instance_type" {
  description = "EC2 type"
  default     = "t2.micro"
}
```
**`modules/ec2/main.tf`:**
```hcl
resource "aws_instance" "linux_vm" {
  ami           = var.ami
  instance_type = var.instance_type
  key_name      = "terraform"
  tags = { Name = "modules-Linux_VM" }
}
```
**`modules/ec2/output.tf`:**
```hcl
output "ec2_vm_public_ip"  { value = aws_instance.linux_vm.public_ip }
output "ec2_vm_private_ip" { value = aws_instance.linux_vm.private_ip }
```
**`modules/s3/main.tf`:** make the bucket name an input. A hard-coded name means the module can be used only once, worldwide.
```hcl
variable "bucket_name" { type = string }
resource "aws_s3_bucket" "this" { bucket = var.bucket_name }
output "bucket_arn" { value = aws_s3_bucket.this.arn }
```
**Root `main.tf`:**
```hcl
module "my_ec2" {
  source = "./modules/ec2"
  ami    = data.aws_ami.al2023.id        # lecture: a hard-coded AMI ID
}
module "my_s3" {
  source      = "./modules/s3"
  bucket_name = "telusko-demo-${var.env}-12345"
}
```
**Root `output.tf`:**
```hcl
output "ec2_vm_public_ip"  { value = module.my_ec2.ec2_vm_public_ip }
output "ec2_vm_private_ip" { value = module.my_ec2.ec2_vm_private_ip }
```
**Flow:**
1. The root module passes inputs.
2. The child module creates resources.
3. The child's outputs are read by the root as `module.<name>.<output>`.

A module **cannot** see the root's variables or resources unless they are passed in, just like function scope. Run `terraform init` again after adding a module.

**Registry modules:** large, tested modules exist, e.g. `terraform-aws-modules/vpc/aws`:
```hcl
module "vpc" {
  source  = "terraform-aws-modules/vpc/aws"
  version = "~> 6.0"        # always pin a version
  name    = "quiz-vpc"
  cidr    = "10.0.0.0/16"
  # azs, private_subnets, public_subnets …
}
```

---

## 12. Multiple resources: `count`, `for_each`, conditions

```hcl
resource "aws_instance" "web" {
  count         = 3                                    # web[0], web[1], web[2]
  ami           = data.aws_ami.al2023.id
  instance_type = "t3.micro"
  tags = { Name = "web-${count.index}" }
}

resource "aws_s3_bucket" "env" {
  for_each = toset(["dev", "qa", "prod"])              # env["dev"] …, stable keys
  bucket   = "telusko-${each.key}-12345"
}

resource "aws_eip" "ip" {
  count = var.create_eip ? 1 : 0                        # conditional resource
}

output "web_ips" { value = aws_instance.web[*].public_ip }   # splat → list
```
- Prefer **`for_each`** with stable keys. With `count`, removing the middle item shifts the indexes and Terraform recreates the later items.
- **`depends_on = [aws_iam_role_policy.x]`** gives an explicit order when there is no reference between resources (rarely needed).
- **`lifecycle`** controls replacement and protection:
  - `create_before_destroy = true`;
  - `prevent_destroy = true` (e.g. for the production DB);
  - `ignore_changes = [tags]`.

---

## 13. Workspaces and environments (lecture 3)

Environments (Dev, QA, UAT, Pilot, Prod) need the **same code** with **different values** and **separate state**.

**Workspaces** give each environment its own state, using the same backend and code:
```bash
terraform workspace show                 # default
terraform workspace list
terraform workspace new dev              # create + switch
terraform workspace select dev           # switch   (select -or-create dev : Terraform ≥ 1.4)
terraform apply -var-file=dev.tfvars
terraform workspace select qa
terraform apply -var-file=qa.tfvars      # separate state → separate resources
terraform workspace delete qa            # only when its state is empty (destroy first)
```
- Local state per workspace is stored in `terraform.tfstate.d/<workspace>/terraform.tfstate`. The `default` workspace uses `./terraform.tfstate`.
- Inside the code, `terraform.workspace` gives the current name:
  ```hcl
  locals { env = terraform.workspace }
  resource "aws_instance" "app" {
    instance_type = local.env == "prod" ? "t3.medium" : "t3.micro"
    tags          = { Name = "quiz-${local.env}" }
  }
  ```
- **Danger:** it's easy to run `apply` in the wrong workspace. Many teams instead use **separate directories or backends per environment** (`envs/dev`, `envs/prod`, each calling the same modules), often with different AWS accounts for prod. Workspaces are fine for similar, short-lived copies.
- Both approaches need **`-var-file`**: a workspace selects the *state*, the tfvars file selects the *values*.

---

## 14. Replacing, importing, refactoring

**Taint / untaint** (lecture) marks a resource to be destroyed and recreated on the next apply:
```bash
terraform taint aws_instance.linux_vm       # deprecated since Terraform 0.15.2
terraform untaint aws_instance.linux_vm
```
Modern replacement, which shows the effect in the plan first:
```bash
terraform plan  -replace="aws_instance.linux_vm"
terraform apply -replace="aws_instance.linux_vm"
```
**Import** brings resources created by hand (console, part 23) under Terraform control:
```hcl
import {                                   # Terraform ≥ 1.5, config-driven
  to = aws_instance.legacy
  id = "i-0abc1234def567890"
}
```
`terraform plan -generate-config-out=generated.tf` can even write the resource block for you. The older CLI form is `terraform import aws_instance.legacy i-0abc…`.

**Rename without destroying** (refactoring):
```hcl
moved {
  from = aws_instance.linux-vm
  to   = aws_instance.linux_vm
}
```
Or `terraform state mv`. **`removed {}`** (1.7+) stops managing a resource without deleting it.

---

## 15. Provisioners vs user data vs Ansible

- Terraform has `provisioner "remote-exec"` / `"local-exec"` blocks that run commands after creation. HashiCorp calls them a **last resort**: they aren't idempotent and aren't tracked in state.
- Prefer:
  - **user data / cloud-init** for simple bootstrap (§7.3);
  - **Ansible** (part 29) for real configuration;
  - **pre-built images** (Packer AMIs / Docker images).
- A common pattern: Terraform creates the instances and outputs their IPs (or writes an Ansible inventory with `local_file`). Then `ansible-playbook` configures them, both called from Jenkins (part 30).

---

## 16. A complete small stack for a Spring Boot app (sketch)

```
infra/
├── versions.tf      # terraform { required_providers … backend "s3" {…} }
├── variables.tf     # region, env, my_ip, instance_type
├── main.tf          # data aws_ami, security groups, EC2 with user_data, RDS
├── outputs.tf       # app_url, db_endpoint
├── dev.tfvars
└── prod.tfvars
```
```hcl
# main.tf (excerpt)
resource "aws_instance" "app" {
  ami                    = data.aws_ami.al2023.id
  instance_type          = var.instance_type
  vpc_security_group_ids = [aws_security_group.app.id]     # 8080 from LB/your IP, 22 from your IP
  iam_instance_profile   = aws_iam_instance_profile.app.name  # e.g. read the jar from S3 without keys
  user_data = templatefile("${path.module}/init.sh.tftpl", {
    jar_s3_uri = "s3://${var.artifact_bucket}/quiz-service.jar"
    db_host    = aws_db_instance.quizdb.address
  })
  tags = { Name = "quiz-${var.env}" }
}

output "app_url" { value = "http://${aws_instance.app.public_ip}:8080" }
```
```bash
# init.sh.tftpl
#!/bin/bash
dnf install -y java-21-amazon-corretto-headless
aws s3 cp ${jar_s3_uri} /opt/app.jar
# + systemd unit from part 28 §27 with SPRING_DATASOURCE_URL=jdbc:postgresql://${db_host}:5432/quizdb
```
```bash
terraform init && terraform workspace select -or-create dev
terraform plan -var-file=dev.tfvars -out=tfplan
terraform apply tfplan
terraform output app_url
terraform destroy -var-file=dev.tfvars        # when done: stop paying
```

---

## 17. Terraform in CI/CD (Jenkins / GitHub Actions)

On a pull request:
- `fmt -check`, `validate`, `plan`;
- post the plan for review;
- optionally security scanners (`tflint`, `checkov`, `trivy config`).

On merge to `main`, apply the saved plan.

Credentials come from an **IAM role** (OIDC from GitHub Actions, an instance role for Jenkins agents), never from stored keys. The remote backend's lock stops two pipelines from applying at once.

```groovy
stage('Terraform') {
    steps {
        dir('infra') {
            sh 'terraform init -input=false'
            sh 'terraform plan -input=false -var-file=dev.tfvars -out=tfplan'
            sh 'terraform apply -input=false tfplan'
        }
    }
}
```

---

## 18. Recommended `.gitignore` for Terraform

```
.terraform/
*.tfstate
*.tfstate.*
crash.log
*.tfvars          # if they contain secrets (otherwise commit non-secret tfvars)
override.tf
override.tf.json
*_override.tf
tfplan
```
**Commit:** `*.tf`, `.terraform.lock.hcl`, and non-secret `*.tfvars`.

---

## 19. Command summary

| Command | Purpose |
|---|---|
| `terraform init [-upgrade] [-reconfigure]` | providers, modules, backend |
| `terraform fmt [-recursive] [-check]` | formatting |
| `terraform validate` | syntax + references |
| `terraform plan [-var-file] [-out=tfplan] [-replace=ADDR] [-refresh-only] [-destroy]` | preview |
| `terraform apply [tfplan] [-auto-approve]` | make changes |
| `terraform destroy [-target=ADDR]` | delete (`-target` only for emergencies) |
| `terraform output [-raw NAME] [-json]` | outputs |
| `terraform show` / `state list` / `state show ADDR` | inspect state |
| `terraform state mv / rm`, `import`, `moved {}`, `removed {}` | refactor / adopt |
| `terraform workspace new/select/list/show/delete` | environments |
| `terraform console` | try expressions |
| `terraform graph` | dependency graph (DOT) |
| `terraform providers` | which providers are used |
| `terraform taint/untaint` | deprecated → `-replace` |

---

## 20. Corrections to the lecturer's notes

| Lecture says / does | Correct / better |
|---|---|
| `access_key`/`secret_key` in `provider "aws"` | never in code; env vars / `aws configure` profile / IAM role (§4) |
| `resource "aws_instance" "linux-vm"` but outputs use `aws_instance.linux_vm` | names must match; this fails with "Reference to undeclared resource" |
| hard-coded `ami-002f6e91abffe6b96` | AMI IDs are per region and change; use `data "aws_ami"` or the SSM parameter |
| `security_groups = ["default"]` | names work only in the default VPC; use `vpc_security_group_ids` + a managed `aws_security_group` |
| user data with `sudo su` and `service httpd start` | user data already runs as root; `systemctl enable --now httpd` |
| `aws_s3_bucket` with `acl` and `versioning {}` inside | deprecated since AWS provider v4; use `aws_s3_bucket_versioning` etc.; ACLs are disabled by default on new buckets |
| fixed bucket names (`telusko4343`) | globally unique, so add a suffix or variable |
| IAM user with `AdministratorAccess` | least privilege; prefer roles |
| `terraform taint/untaint` | deprecated (0.15.2+); `terraform apply -replace=ADDR` |
| "`.lock.hcl` locks provider versions to avoid CI/CD conflicts" | `.terraform.lock.hcl` pins provider versions/checksums (commit it); **state locking** is a different thing (backend: S3 `use_lockfile` / DynamoDB / HCP) |
| local `.tfstate` only | fine for learning; teams need a remote, locked, encrypted backend; never commit state |
| `apply --auto-approve` everywhere | review the plan; auto-approve only on a saved, reviewed plan in CI |
| workspaces as the environment strategy | OK for similar copies; many teams prefer separate directories/backends/accounts per environment |

---

## 21. Common errors

| Error | Cause | Fix |
|---|---|---|
| `No valid credential sources found` | no AWS credentials | env vars / `aws configure` / `AWS_PROFILE` / IAM role |
| `InvalidAMIID.NotFound` | AMI from another region or deregistered | data source lookup; check the region |
| `Reference to undeclared resource` | name mismatch (`linux-vm` vs `linux_vm`) | use one name |
| `Inconsistent dependency lock file` / provider not installed | lock file changed / no init | `terraform init` (or `init -upgrade`) |
| `Error acquiring the state lock` | another run holds the lock, or a crashed run left it | wait; if sure it's stale: `terraform force-unlock <ID>` |
| `BucketAlreadyExists` | global S3 name taken | unique name/suffix |
| `AccessControlListNotSupported` | setting ACLs on a bucket with ACLs disabled | remove `acl`; use bucket policies / public access block |
| `BucketNotEmpty` on destroy | objects inside | empty it or `force_destroy = true` (careful) |
| `UnauthorizedOperation` / `AccessDenied` | IAM permissions missing | add the specific permission |
| `Error: Invalid reference` / `Unsupported argument` | typo or wrong provider version docs | check the docs for your provider version; `terraform validate` |
| `InvalidKeyPair.NotFound` | `key_name` doesn't exist in that region | create it / `aws_key_pair` |
| `Unsupported Terraform Core version` | `required_version` mismatch | install the right version (tfenv / winget) |
| plan wants to **replace** something unexpectedly | changed a force-new attribute (AMI, security_groups names, user_data with replace flag) | read the plan; use `lifecycle`/`ignore_changes` if intended |

---

## Quick Revision

| Concept | One-liner |
|---|---|
| IaC | infrastructure described in versioned code; declarative, repeatable, reviewable |
| Terraform | HashiCorp IaC tool (2014), HCL, multi-cloud via providers; BSL since 1.6; OpenTofu = open fork |
| Provider | plugin for an API (`hashicorp/aws`), pinned in `required_providers` |
| Resource / data | create & manage / read existing |
| Variables / locals / outputs | inputs (`var.x`) / helpers (`local.x`) / results (`output`, `module.m.x`) |
| Workflow | `init → fmt → validate → plan → apply → destroy` |
| Plan symbols | `+` create, `~` update, `-/+` replace, `-` destroy |
| Credentials | env vars, profiles, IAM roles; never in `.tf` |
| AMI | per region; look up with `data "aws_ami"` / SSM parameter |
| User data | root bootstrap script at first boot; cloud-init log |
| State | maps code ↔ real IDs; secrets inside; never in Git; remote backend + locking for teams |
| `.terraform.lock.hcl` | provider version pins: commit it |
| Modules | folders of `.tf`; root calls child with inputs, reads outputs; pin registry versions |
| `count` / `for_each` | multiple instances; `for_each` has stable keys |
| `lifecycle` | `create_before_destroy`, `prevent_destroy`, `ignore_changes` |
| Workspaces | separate state per workspace; `terraform.workspace`; plus `-var-file` |
| Replace / import / moved | `-replace` (not taint), `import {}`, `moved {}` |
| Terraform + Ansible + Jenkins | provision → configure → orchestrated by CI/CD |

---

## Check Yourself

1. What is the difference between declarative and imperative infrastructure code?
<details><summary>Answer</summary>Declarative (Terraform) describes the desired end state, and the tool computes the create/update/delete steps; running it again changes nothing if already correct. Imperative scripts list the steps, so running them twice can create duplicates.</details>

2. Terraform vs Ansible: which would you use to create an EC2 instance, and which to install Tomcat on it?
<details><summary>Answer</summary>Terraform provisions the instance (plus security group, RDS…) and tracks it in state. Ansible configures software inside it (Java, Tomcat, the WAR). They are often combined.</details>

3. Why is putting `access_key`/`secret_key` in `provider "aws"` dangerous, and what should you do instead?
<details><summary>Answer</summary>The <code>.tf</code> files go into Git, and leaked keys are found and abused within minutes. Use <code>AWS_ACCESS_KEY_ID</code>/<code>AWS_SECRET_ACCESS_KEY</code> env vars, an <code>aws configure</code> profile, SSO, or best of all an IAM role (EC2/CI), with least-privilege permissions.</details>

4. What do `init`, `plan` and `apply` each do?
<details><summary>Answer</summary><code>init</code> downloads providers and modules and configures the backend (creating <code>.terraform/</code> and the lock file). <code>plan</code> compares code, state and real resources and shows the changes. <code>apply</code> performs them after confirmation, or applies a saved plan file.</details>

5. In a plan, what do `+`, `~`, `-/+` and `-` mean, and why must you read `-/+` carefully?
<details><summary>Answer</summary>Create, update in place, replace (destroy then create), and destroy. Replacement deletes the existing resource (e.g. a VM with data, or a database), so make sure that's intended.</details>

6. The lecture's outputs reference `aws_instance.linux_vm` but the resource is `"linux-vm"`. What happens?
<details><summary>Answer</summary><code>validate</code>/<code>plan</code> fails with "Reference to undeclared resource", because references must use the exact local name. Rename one so both match (prefer <code>linux_vm</code>).</details>

7. Why not hard-code an AMI ID, and what's the alternative?
<details><summary>Answer</summary>AMI IDs differ per region and are replaced when new images are published, so the ID fails elsewhere or later (<code>InvalidAMIID.NotFound</code>). Use <code>data "aws_ami"</code> with owner and name filters, or the SSM parameter <code>/aws/service/ami-amazon-linux-latest/…</code>.</details>

8. What's wrong with `sudo su` in the lecture's user data, and when does user data run?
<details><summary>Answer</summary>User data already runs as root, so <code>sudo su</code> is pointless (in a non-interactive script it opens a shell that just exits). It runs once at first boot; check <code>/var/log/cloud-init-output.log</code>. Use <code>systemctl enable --now httpd</code> so the service also starts after reboots.</details>

9. List the ways to give a variable a value, from lowest to highest priority.
<details><summary>Answer</summary>The <code>default</code> in the variable block; <code>TF_VAR_name</code> environment variable; <code>terraform.tfvars</code> / <code>*.auto.tfvars</code>; <code>-var-file=…</code>; <code>-var 'name=value'</code>. Without any value, Terraform prompts.</details>

10. Why does `sensitive = true` not make a password safe?
<details><summary>Answer</summary>It only hides the value in CLI output. The value is still stored in plain text in the state file. Protect the state (encrypted remote backend, restricted access) or avoid secrets in Terraform (e.g. <code>manage_master_user_password</code>, Secrets Manager).</details>

11. What is the state file for, and why should it never be committed?
<details><summary>Answer</summary>It maps configuration addresses to real resource IDs and attributes, so Terraform knows what exists and what to change or destroy. It contains secrets and must be shared safely with locking, so it belongs in a remote backend, not Git.</details>

12. `.terraform.lock.hcl` vs state locking?
<details><summary>Answer</summary>The lock file pins provider versions and checksums chosen by <code>init</code>; commit it for reproducible builds. State locking prevents two concurrent runs from modifying the same state; it is provided by the backend (S3 <code>use_lockfile</code>, formerly DynamoDB, or HCP Terraform).</details>

13. Rewrite the lecture's S3 bucket for the current AWS provider.
<details><summary>Answer</summary><code>aws_s3_bucket</code> with a unique <code>bucket</code> name (no <code>acl</code>/<code>versioning</code> inside), plus <code>aws_s3_bucket_versioning</code> with <code>versioning_configuration { status = "Enabled" }</code> and <code>aws_s3_bucket_public_access_block</code>. ACLs are disabled by default on new buckets.</details>

14. How do root and child modules communicate?
<details><summary>Answer</summary>The root passes arguments that match the child's <code>variable</code> blocks (<code>module "my_ec2" { source = "./modules/ec2", ami = … }</code>). The child exposes <code>output</code>s, which the root reads as <code>module.my_ec2.ec2_vm_public_ip</code>. A child can't see the root's variables otherwise.</details>

15. Why prefer `for_each` over `count` for a list of buckets?
<details><summary>Answer</summary><code>for_each</code> keys instances by stable keys (<code>env["qa"]</code>). With <code>count</code>, removing an item in the middle shifts the indexes, and Terraform destroys and recreates the following resources.</details>

16. How do workspaces separate environments, and what do they not do?
<details><summary>Answer</summary>Each workspace has its own state (<code>terraform.tfstate.d/&lt;ws&gt;/</code>) for the same code, and <code>terraform.workspace</code> can drive names and sizes. They don't change variable values by themselves (use <code>-var-file=dev.tfvars</code>), and they share the backend and credentials. Many teams use separate directories and accounts for prod.</details>

17. `terraform taint` is deprecated. What replaces it, and why is it better?
<details><summary>Answer</summary><code>terraform plan/apply -replace="aws_instance.linux_vm"</code>. It shows the replacement in the plan you approve, instead of silently marking state beforehand.</details>

18. How do you bring an EC2 instance created in the console (part 23) under Terraform?
<details><summary>Answer</summary>Write an <code>import { to = aws_instance.legacy, id = "i-…" }</code> block (or use <code>terraform import</code>). Optionally generate the config with <code>plan -generate-config-out=generated.tf</code>, then <code>plan</code>/<code>apply</code> until there are no changes.</details>

19. What does `lifecycle { prevent_destroy = true }` protect against?
<details><summary>Answer</summary>Any plan that would destroy that resource (including replacement) fails. Useful for production databases or state buckets.</details>

20. Why are provisioners a last resort, and what do you use instead?
<details><summary>Answer</summary>They run imperative commands outside Terraform's state model, aren't idempotent, and failures leave resources half-configured. Prefer user data/cloud-init, pre-baked images (Packer/Docker), or a configuration tool like Ansible after provisioning.</details>

21. What changed about Terraform's licence, and what is OpenTofu?
<details><summary>Answer</summary>Since August 2023 (v1.6) Terraform uses the Business Source License: free to use, but not for competing hosted products. OpenTofu is the Linux Foundation's open-source fork (MPL), largely compatible (<code>tofu</code> CLI).</details>

22. Describe a safe CI flow for Terraform changes.
<details><summary>Answer</summary>On a PR: <code>fmt -check</code>, <code>validate</code>, linters and security scanners, then <code>plan -out=tfplan</code>, with the plan posted for review. After approval and merge: <code>apply tfplan</code>, using IAM-role or OIDC credentials and a remote, locked state. No local applies to shared environments.</details>
