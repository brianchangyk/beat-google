# BeatGoogle: build with Maven, run on a small Java 17 image.

# ---- build ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- run ----
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/beat-google-*.jar app.jar
# saved evaluation searches: used before paying, so they stay free after a restart
COPY eval/search_results ./eval/search_results
# the online version: /api/pages and /api/sites are off (they download any address they are given)
ENV BEATGOOGLE_WEB_URL_APIS_ENABLED=false
# fit in a small free-plan container (512 MB)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC"
EXPOSE 8080
# SERPAPI_API_KEY comes from the host's secret settings; PORT is set by Render (default 8080)
CMD ["java", "-jar", "app.jar"]
