# Shows which arrays a serialization filter is asked about, and that maxarray
# does not cover an array that a library allocates itself. See README.md.
FROM eclipse-temurin:21-jdk AS build
# Guava 24.1 allocates eagerly (CVE-2018-10237); 24.1.1 fixes it.
ADD --chmod=644 --checksum=sha256:31bfe27bdf9cba00cb4f3691136d3bc7847dfc87bfe772ca7a9eb68ff31d79f5 \
    https://repo1.maven.org/maven2/com/google/guava/guava/24.1-jre/guava-24.1-jre.jar /guava/guava-24.1.jar
ADD --chmod=644 --checksum=sha256:490c16878c7a2c22e136728ad473c4190b21b82b46e261ba84ad2e4a5c28fbcf \
    https://repo1.maven.org/maven2/com/google/guava/guava/24.1.1-jre/guava-24.1.1-jre.jar /guava/guava-24.1.1.jar
COPY src /src
RUN javac -d /app /src/ArrayChecks.java \
 && javac -cp /guava/guava-24.1.jar -d /app /src/EagerAllocation.java

FROM eclipse-temurin:21-jre
COPY --from=build /app /opt/app
COPY --from=build /guava /opt/guava
RUN useradd --system --no-create-home sandbox
USER sandbox
ENTRYPOINT ["java", "-Xmx256m"]
CMD ["-cp", "/opt/app", "ArrayChecks"]
