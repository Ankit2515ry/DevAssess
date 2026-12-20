# Runs black-box tests against the application of a candidate (design 04 §5).
# Only our own code runs in this image, never the candidate's.
FROM maven:3.9-eclipse-temurin-25 AS libraries
COPY pom.xml /tmp/runner/pom.xml
RUN mvn -B -ntp -q -f /tmp/runner/pom.xml dependency:copy-dependencies -DoutputDirectory=/libraries

FROM maven:3.9-eclipse-temurin-25
COPY --from=libraries /libraries /opt/runner/libraries
COPY --chmod=755 run-tests.sh /opt/runner/run-tests.sh
ENTRYPOINT []
