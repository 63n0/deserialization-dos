# Shows how deep a serialization filter counts the payloads of
# java/jdk/turtles, and which of them maxdepth stops. See README.md.
# JDK_VERSION selects the JRE that runs it (11, 17, 21, 25, ...).
ARG JDK_VERSION=21

FROM eclipse-temurin:21-jdk AS build
COPY src /src
RUN javac --release 11 -d /app /src/FilterDepth.java

FROM eclipse-temurin:${JDK_VERSION}-jre
COPY --from=build /app /opt/app
USER 65532:65532
ENTRYPOINT ["java", "-Xmx256m", "-cp", "/opt/app", "FilterDepth"]
