FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN ./gradlew --no-daemon --version > /dev/null
COPY api api
COPY src src
COPY velocity velocity
COPY sdk/java/build.gradle.kts sdk/java/build.gradle.kts
RUN ./gradlew --no-daemon :installDist -x test

FROM docker:29.10.1-cli AS docker

FROM eclipse-temurin:25-jre
RUN userdel --remove ubuntu \
    && groupadd --gid 1000 marmot \
    && useradd --uid 1000 --gid marmot --home-dir /var/lib/marmot --no-create-home marmot \
    && mkdir -p /var/lib/marmot /etc/marmot \
    && chown marmot:marmot /var/lib/marmot
COPY --from=docker /usr/local/bin/docker /usr/local/bin/docker
COPY --from=build /src/build/install/marmot /opt/marmot
COPY marmot.example.yml /etc/marmot/marmot.example.yml
USER marmot
ENV MARMOT_API_LISTEN=0.0.0.0:8742
EXPOSE 8742
HEALTHCHECK --interval=30s --timeout=10s --start-period=30s CMD ["/opt/marmot/bin/marmot", "health"]
ENTRYPOINT ["/opt/marmot/bin/marmot"]
