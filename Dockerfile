# syntax=docker/dockerfile:1

# RoleLens as it runs on the internet: the page and the API in one container, for people who don't know each other.
# On your own computer, use docker-compose.yml. To try this image there, use docker-compose.online.yml.

FROM node:24-alpine AS web
WORKDIR /build
COPY web/package.json web/package-lock.json ./
RUN npm ci
COPY web .
# The page tells its visitors that everything is deleted after a day (web/src/online.ts).
RUN VITE_ONLINE=true npm run build

FROM maven:3-eclipse-temurin-21 AS api
WORKDIR /build
COPY api/pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline
COPY api/src ./src
# Spring Boot serves the files of this folder.
COPY --from=web /build/dist ./src/main/resources/static
# Unpacked, because Java can't prepare the classes of a jar that is inside another one (see the next stage).
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
    && cp target/api-*.jar app.jar \
    && java -Djarmode=tools -jar app.jar extract --destination /app
COPY <<OPTIONS /app/java.options
# For a small server: half of its memory for the objects, and no time spent on what only helps a busy one.
-XX:MaxRAMPercentage=50
-XX:+UseSerialGC
-XX:TieredStopAtLevel=1
OPTIONS

FROM eclipse-temurin:21-jre AS java

# A start takes 20 seconds of processor, and a small server gives 5 before it slows down. So RoleLens starts once here, on
# an empty database that is thrown away, and Java keeps its classes in app.jsa. The next starts take 8 seconds. It also
# proves that this version starts, that its migrations work and that it has its legal notice, before a host gets it.
FROM postgres:17 AS start
COPY --from=java /opt/java/openjdk /opt/java/openjdk
COPY --from=api /app /app
WORKDIR /app
RUN export POSTGRES_PASSWORD=unused DATABASE_URL=postgresql://postgres:unused@127.0.0.1/postgres \
        MISTRAL_API_KEY=unused NOTICE_NAME=unused NOTICE_EMAIL=unused \
    && (docker-entrypoint.sh postgres > /tmp/postgres.log 2>&1 &) \
    && timeout 60 sh -c 'until pg_isready -q -h 127.0.0.1; do sleep 0.2; done' \
    && /opt/java/openjdk/bin/java @java.options -Xmx256m -XX:ArchiveClassesAtExit=app.jsa -Xlog:cds=error,cds+dynamic=error \
        -Dspring.context.exit=onRefresh -jar app.jar --spring.profiles.active=online \
    && test -s app.jsa

FROM java
WORKDIR /app
RUN useradd --system --no-create-home appuser
COPY --from=start /app .
USER appuser
EXPOSE 8080
# The profile is part of the image, not a setting of the host: forgotten there, everybody would share the same CV.
ENTRYPOINT ["java", "@java.options", "-XX:SharedArchiveFile=app.jsa", "-jar", "app.jar", "--spring.profiles.active=online"]
