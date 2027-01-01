FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /app
COPY pom.xml checkstyle.xml spotbugs-exclude.xml ./
COPY src ./src
RUN mvn -B -q package

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70.0"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
