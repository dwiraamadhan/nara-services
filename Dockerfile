# Stage 1: Build Spring Boot 4.2.0 JAR with Java 25 & Maven Wrapper
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /workspace

COPY mvnw mvnw.cmd ./
COPY .mvn .mvn
COPY pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src src
RUN ./mvnw package -DskipTests -B

# Stage 2: Minimal Java 25 JRE Runtime
FROM eclipse-temurin:25-jre
WORKDIR /app

RUN groupadd -r nara && useradd -r -g nara nara
COPY --from=builder /workspace/target/*.jar app.jar
RUN chown -R nara:nara /app
USER nara

EXPOSE 8080

ENTRYPOINT ["java", "-Xmx350m", "-Xss256k", "-XX:+UseContainerSupport", "-jar", "/app/app.jar"]