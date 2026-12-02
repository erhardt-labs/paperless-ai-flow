# Stage 1: Build stage with full JDK and Maven
FROM docker.io/library/maven:3.10-eclipse-temurin-25@sha256:b4410cb65ff3657c711920266bb61a6aa66604e844a60de1524410bf90c30a3e AS build

# Set working directory
WORKDIR /app

# Copy pom files for dependency resolution
COPY pom.xml ./
COPY app/pom.xml ./app/
COPY paperless-ngx-client/pom.xml ./paperless-ngx-client/
COPY lombok.config ./
COPY app/lombok.config ./app/

# Pre-fetch dependencies to speed up subsequent builds
# (Tests are skipped here because we just want dependencies cached)
RUN mvn -B -q -DskipTests dependency:go-offline

# Copy source code
COPY app/src/ ./app/src/
COPY paperless-ngx-client/src/ ./paperless-ngx-client/src/

# Build the application JAR (skip tests for faster container builds)
# If you want tests, remove -DskipTests
RUN mvn -B -DskipTests package

# Stage 2: Runtime stage with minimal JRE
FROM docker.io/library/eclipse-temurin:25-jre@sha256:9d77fb5aea608a432ba5d27f56955e785b8f7f2f646672f702d1c662d4de556c AS runtime

# Set working directory
WORKDIR /app

# Create config directory
RUN mkdir -p /app/config

# Copy the built JAR from builder stage
COPY --from=build /app/app/target/*.jar app.jar
COPY /app/src/main/resources/application.yaml /app/config/application.yaml

# Allow passing extra JVM options at runtime
ENV JAVA_OPTS="-Dspring.config.location=file:/app/config/application.yaml -XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:InitialRAMPercentage=25.0 -XX:+ExitOnOutOfMemoryError"

# Run as non-root
USER 1000:1000

# Start the app
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
