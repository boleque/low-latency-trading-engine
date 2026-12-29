# syntax=docker/dockerfile:1
# One file for all images, choose with --target:
#   docker build --target gateway-in     -t hft/gateway-in .
#   docker build --target trading-engine -t hft/trading-engine .
#   docker build --target gateway-out    -t hft/gateway-out .
#   docker build --target media-driver   -t hft/media-driver .

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
# The media driver gets the same Aeron version as the applications: they talk through shared memory files.
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q package dependency:copy-dependencies -DskipTests \
        -pl gateway-in,trading-engine,gateway-out -am \
        -DincludeScope=runtime -DincludeGroupIds=io.aeron,org.agrona,org.hdrhistogram \
        -DoutputDirectory=/media-driver/lib

FROM eclipse-temurin:21-jre AS runtime
# The application and the media driver must have the same user to share the Aeron directory.
RUN useradd --uid 10001 --no-create-home --shell /usr/sbin/nologin hft
WORKDIR /app
USER 10001

FROM runtime AS gateway-in
COPY --from=build /src/gateway-in/target/gateway-in-*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime AS trading-engine
COPY --from=build /src/trading-engine/target/*-exec.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime AS gateway-out
COPY --from=build /src/gateway-out/target/gateway-out-*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]

FROM runtime AS media-driver
COPY --from=build /media-driver/lib lib
# aeron.dir is a subdirectory of the shared volume: the driver deletes and creates it on start.
ENTRYPOINT ["java", \
    "--add-opens=java.base/jdk.internal.misc=ALL-UNNAMED", \
    "-Daeron.dir=/aeron/driver", \
    "-Daeron.dir.delete.on.start=true", \
    "-Daeron.threading.mode=SHARED", \
    "-cp", "lib/*", \
    "io.aeron.driver.MediaDriver"]
