FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY target/query-manager.jar app.jar
EXPOSE 8087
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
