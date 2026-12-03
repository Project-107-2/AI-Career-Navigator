FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /project
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /project/target/ai-career-navigator-1.0-SNAPSHOT.jar app.jar
EXPOSE 4567
ENTRYPOINT ["java", "-jar", "app.jar"]
