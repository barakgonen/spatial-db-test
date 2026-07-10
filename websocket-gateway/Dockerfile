FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY target/websocket-gateway.jar app.jar
EXPOSE 8084
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
