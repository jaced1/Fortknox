
FROM maven:3.9.9-eclipse-temurin-21 AS build

WORKDIR /build

COPY FK-BINDS/pom.xml .
COPY FK-BINDS/src ./src

RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /build/target/fk-binds-1.0.0.jar /app/fk-binds.jar

RUN mkdir -p /app/data

CMD ["java", "-jar", "/app/fk-binds.jar"]
