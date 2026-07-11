FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY target/query-results-manager.jar app.jar
EXPOSE 8086
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
