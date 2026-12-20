#!/bin/sh
# Compiles the tests in /suite and runs them. They find the application at $BASE_URL.
set -e
mkdir -p /tmp/classes
javac -d /tmp/classes -cp '/opt/runner/libraries/*' $(find /suite -name '*.java')
exec java -Xmx256m -cp '/tmp/classes:/opt/runner/libraries/*' org.junit.platform.console.ConsoleLauncher \
  execute --scan-classpath=/tmp/classes --reports-dir=/results/reports --disable-banner --details=tree
