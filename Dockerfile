FROM eclipse-temurin:17-jre

ARG JAR_FILE
WORKDIR /app
COPY ${JAR_FILE} /app/app.jar

ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70.0"

ENTRYPOINT ["java", "-jar", "/app/app.jar"]