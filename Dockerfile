FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline
COPY src/ src/
RUN mvn -B -ntp -DskipTests package
FROM eclipse-temurin:21-jre-noble
WORKDIR /app
RUN apt-get update && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r ledger && useradd -r -g ledger ledger
COPY --from=build /src/target/ledgerbridge-0.2.0-SNAPSHOT.jar app.jar
USER ledger
EXPOSE 8080
ENTRYPOINT ["java","-jar","app.jar"]
