# Shows how common ways of calling ObjectInputStream.readObject handle the
# StackOverflowError of java/jdk/turtles. See README.md.
# JDK_VERSION selects the JRE that runs it (8, 11, 17, 21, 25, ...).
ARG JDK_VERSION=21

FROM eclipse-temurin:21-jdk AS build
COPY src /src
RUN javac -nowarn -Xlint:-options --release 8 -d /app /src/Handling.java

FROM eclipse-temurin:${JDK_VERSION}-jre
COPY --from=build /app /opt/app
USER 65532:65532
# Lets the program create the XString of the toString() payload on Java 9 and later. Java 8
# ignores the variable. Deserializing the payload doesn't need the export.
ENV JDK_JAVA_OPTIONS="--add-exports=java.xml/com.sun.org.apache.xpath.internal.objects=ALL-UNNAMED"
ENTRYPOINT ["java", "-Xmx256m", "-cp", "/opt/app", "Handling"]
