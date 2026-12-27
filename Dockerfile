# Étape 1 : construction du jar avec Maven (les tests tournent dans Jenkins, pas ici)
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q clean package -DskipTests

# Étape 2 : image d'exécution, JRE seul, utilisateur non root
FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app \
    && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /src/target/smartcampus-*.jar app.jar
USER app

# Heure du campus : les créneaux, rappels et heures d'ouverture en dépendent
ENV TZ=Africa/Casablanca \
    PORT=8081
EXPOSE 8081

HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 \
  CMD curl -fsS "http://localhost:${PORT}/api/health" || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
