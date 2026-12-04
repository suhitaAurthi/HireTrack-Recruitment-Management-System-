# ==============================================================================
# Multi-Stage Dockerfile for HireTrack (Spring Boot 3.3 + Java 21)
# Combines Alpine layered runtime (Member 2) with Render & Windows fixes (develop)
# ==============================================================================

# ---------- Stage 1: Build & extract Spring Boot layers ----------
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /workspace

# Copy Maven wrapper and POM first for dependency layer caching
COPY pom.xml mvnw ./
COPY .mvn .mvn

# Strip Windows CRLF line endings from mvnw, make executable, and cache dependencies
RUN sed -i 's/\r$//' mvnw && chmod +x ./mvnw && ./mvnw dependency:go-offline -B || true

# Copy source and package executable JAR
COPY src src
RUN ./mvnw clean package -DskipTests -B

# Extract fat JAR layers for optimal Docker layer caching
RUN java -Djarmode=layertools -jar target/*.jar extract --destination target/extracted

# ---------- Stage 2: Lightweight, non-root runtime image ----------
FROM eclipse-temurin:21-jre-alpine AS runner
WORKDIR /app

# Non-root user + persistent CV resume uploads directory
RUN addgroup -S appgroup && adduser -S appuser -G appgroup \
    && mkdir -p /app/uploads/resumes \
    && chown -R appuser:appgroup /app/uploads

# Copy layered Spring Boot application files from builder stage
COPY --from=builder --chown=appuser:appgroup /workspace/target/extracted/dependencies/ ./
COPY --from=builder --chown=appuser:appgroup /workspace/target/extracted/spring-boot-loader/ ./
COPY --from=builder --chown=appuser:appgroup /workspace/target/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=appuser:appgroup /workspace/target/extracted/application/ ./

USER appuser

# Keep JVM comfortably inside Render's 512 MB free-tier RAM limit
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Xss512k -Djava.security.egd=file:/dev/./urandom"

# Render injects PORT (10000 by default); locally falls back to 8081
EXPOSE 8081

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher"]