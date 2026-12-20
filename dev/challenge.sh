#!/bin/bash
# Builds the stack images, and checks, grades and publishes challenges. See dev/README.md.
#   dev/challenge.sh images                        build the images in stacks/
#   dev/challenge.sh validate <slug>|all           starter and reference solution in containers
#   dev/challenge.sh grade <slug> <folder>         grade a folder like a submission
#   dev/challenge.sh publish <slug>|all            validate, upload, and show it in the catalog
# The slugs are the names of the folders in dev/challenges.
set -euo pipefail
cd "$(dirname "$0")/.."

JAR=grading/challenge-cli/target/challenge-cli.jar
value() { grep -m1 "^$1=" dev/.env | cut -d= -f2-; }

images() {
  echo "Building the images (the first time takes some minutes)"
  docker build -q --build-arg RUNNER_UID="$(id -u)" -t devassess-stacks/java-spring-maven:1 stacks/java-spring-maven
  docker build -q --build-arg RUNNER_UID="$(id -u)" -t devassess-stacks/python-django:1 stacks/python-django
  docker build -q --build-arg RUNNER_UID="$(id -u)" -t devassess-stacks/node-express:1 stacks/node-express
  docker build -q -t devassess-stacks/blackbox-junit:1 stacks/blackbox-junit
}

case "${1:-}" in
  images) images; exit ;;
  validate|grade|publish) ;;
  *) sed -n '2,7s/^# \{0,1\}//p' "$0"; exit 1 ;;
esac
[ -f "$JAR" ] || { echo "$JAR is missing. Build first: ./mvnw verify"; exit 1; }
for image in java-spring-maven:1 python-django:1 node-express:1 blackbox-junit:1; do
  docker image inspect "devassess-stacks/$image" > /dev/null 2>&1 || { images; break; }
done

# The secrets go through the environment, so they are not visible in the list of processes
options=()
if [ "$1" = publish ]; then
  for name in S3_ACCESS_KEY S3_SECRET_KEY CHALLENGE_CLI_SECRET; do
    secret=$(value "$name") || { echo "$name is missing in dev/.env. Run: dev/services.sh secrets"; exit 1; }
    export "$name=$secret"
  done
  # A local Java sandbox gets 2 GB, not 3 GB, because everything runs on one computer
  options=(--max-sandbox-memory 2048)
fi
exec java --enable-native-access=ALL-UNNAMED -Xmx512m -jar "$JAR" "$@" "${options[@]}"
