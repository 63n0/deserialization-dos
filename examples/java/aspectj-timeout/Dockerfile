# Weaves an interruption check into the hashCode() methods of java.util and runs the sandbox
# with the woven classes patched into java.base. See README.md.
FROM eclipse-temurin:24-jdk AS build
ARG ASPECTJ_VERSION=1.9.27
ADD --checksum=sha256:6c3b157c907a55d30b9f1a340710899ef40d2ef06ebccd08ad65715fb091c5c9 \
    https://repo1.maven.org/maven2/org/aspectj/aspectjtools/${ASPECTJ_VERSION}/aspectjtools-${ASPECTJ_VERSION}.jar /aj/aspectjtools.jar
ADD --checksum=sha256:e7676b8c0fe1eb2f7184061a53da2c37bc9f51ec41298447a8cc233a8a192c3a \
    https://repo1.maven.org/maven2/org/aspectj/aspectjrt/${ASPECTJ_VERSION}/aspectjrt-${ASPECTJ_VERSION}.jar /aj/aspectjrt.jar
COPY src /src
WORKDIR /build
RUN javac -d app /src/Extract.java /src/Sandbox.java /src/Bench.java \
 && java -cp app Extract in \
 && java -cp /aj/aspectjtools.jar org.aspectj.tools.ajc.Main -21 -Xlint:ignore \
      -classpath /aj/aspectjrt.jar -inpath in -d woven /src/dsdosguard/InterruptCheck.aj \
 && mkdir rt && cd rt && jar xf /aj/aspectjrt.jar org

FROM eclipse-temurin:24-jre
COPY --from=build /build/app /opt/app
COPY --from=build /build/woven /opt/woven
COPY --from=build /build/rt /opt/rt
RUN useradd --system --no-create-home sandbox
USER sandbox
# Woven by default; override the entrypoint with "java -cp /opt/app" for the unwoven JDK.
ENTRYPOINT ["java", "--patch-module", "java.base=/opt/woven:/opt/rt", "-cp", "/opt/app"]
CMD ["Sandbox"]
