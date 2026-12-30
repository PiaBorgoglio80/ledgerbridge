FROM maven:3.10.2-eclipse-temurin-27 AS build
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
COPY --from=build /src/target/ledgerbridge.jar app.jar
USER ledger
EXPOSE 8080
ENTRYPOINT ["java","-jar","app.jar"]
