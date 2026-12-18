# DailyCiney in one container: the React site is built, the Spring Boot backend is built, and the backend serves both.
# Render builds this from the GitHub repository (see render.yaml). It runs anywhere Docker runs:
#   docker build -t dailyciney . && docker run -p 8080:8080 -e DATABASE_URL=postgresql://... dailyciney

# 1. The website (frontend/dist)
FROM node:22-alpine AS site
WORKDIR /site
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# 2. The backend (one runnable jar)
FROM eclipse-temurin:21-jdk AS backend
WORKDIR /backend
COPY backend/ ./
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew \
    && ./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx768m bootJar -x test

# 3. What runs
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S dailyciney && adduser -S dailyciney -G dailyciney
WORKDIR /app
COPY --from=backend /backend/build/libs/dailyciney-backend.jar app.jar
COPY --from=site /site/dist ./site
RUN mkdir -p data && chown -R dailyciney:dailyciney /app
USER dailyciney

# Memory is sized for a 512 MB instance: about 300 MB in use with IMDb's full ratings file loaded.
# TZ: dates ("today", "this week") and the daily jobs follow India time, as they did on the PC. Render's clock is UTC.
ENV DAILYCINEY_SITE_DIR=/app/site/ \
    PORT=8080 \
    TZ=Asia/Kolkata \
    JAVA_TOOL_OPTIONS="-Xmx256m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m -Xss512k -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
