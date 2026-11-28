# syntax=docker/dockerfile:1

# 1. Frontend
FROM node:22.21.1-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# 2. Backend
FROM maven:3.9.11-eclipse-temurin-21 AS api
WORKDIR /api
COPY backend/pom.xml ./
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
RUN mvn -B -q -DskipTests package && cp target/testloom-*.jar /api/app.jar

# 3. Runtime
FROM eclipse-temurin:21.0.9_10-jre-alpine
RUN addgroup -S testloom && adduser -S -G testloom testloom
WORKDIR /app
COPY --from=api /api/app.jar app.jar
COPY --from=web /web/dist ./static
USER testloom
ENV TESTLOOM_STATIC_DIR=file:/app/static/ PORT=8080
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health | grep -q '"UP"' || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
