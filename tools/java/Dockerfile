# Payload generator for Java. See tools/SPEC.md and tools/java/README.md.
#
#   docker build -t dsdos-java tools/java
#   docker build -t dsdos-java:jdk8 --build-arg JDK_VERSION=8 tools/java
#
# JDK_VERSION selects the JDK that `test` deserializes with (8, 11, 17, 21, 25, ...).
# The tool itself is compiled for Java 8, so it runs on all of them.
ARG JDK_VERSION=21

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY src/ src/
COPY MANIFEST.MF .
RUN mkdir -p /out/classes \
 && javac -nowarn -Xlint:-options --release 8 -d /out/classes $(find src -name '*.java') \
 && jar --create --file /out/dsdos.jar --manifest MANIFEST.MF -C /out/classes .

FROM eclipse-temurin:${JDK_VERSION}-jre
COPY --from=build /out/dsdos.jar /opt/dsdos/dsdos.jar
WORKDIR /work
USER 65532:65532
# The tool's own JVM stays small; `test` starts a separate JVM with -Xmx set by --memory.
ENTRYPOINT ["java", "-Xmx128m", "-jar", "/opt/dsdos/dsdos.jar"]
