# Programs for Pre-Allocation on Java: readers that wait for declared elements,
# and classes that allocate from a declared length, grow their storage, or are
# written through a proxy holding an Object[]. See README.md.
FROM eclipse-temurin:21-jdk AS build
COPY src /src
RUN javac --release 11 -d /app /src/ProxyChecks.java /src/WaitingReaders.java

FROM eclipse-temurin:21-jre
COPY --from=build /app /opt/app
RUN useradd --system --no-create-home sandbox
USER sandbox
ENTRYPOINT ["java", "-cp", "/opt/app"]
CMD ["-Xmx256m", "ProxyChecks"]
