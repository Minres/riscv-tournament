FROM ubuntu:24.04

RUN apt update
RUN DEBIAN_FRONTEND=noninteractive apt install -y curl gpg
RUN curl -sL "https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x2EE0EA64E40A89B84B2DF73499E82A75642AC823" | gpg --dearmor -o /etc/apt/keyrings/scalasbt.gpg
RUN echo "deb [signed-by=/etc/apt/keyrings/scalasbt.gpg] https://repo.scala-sbt.org/scalasbt/debian all main" | tee /etc/apt/sources.list.d/sbt.list
RUN apt update
RUN DEBIAN_FRONTEND=noninteractive apt install -y openjdk-21-jdk sbt verilator make g++
ARG SBT_VERSION=1.10.2
ARG SCALA_VERSION=2.12.19
USER ubuntu
ENV SBT_OPTS="-Dsbt.boot.directory=/home/ubuntu/.sbt/boot -Dsbt.ivy.home=/home/ubuntu/.ivy2"
ENV COURSIER_CACHE=/home/ubuntu/.cache/coursier
RUN mkdir -p /tmp/sbt-preload && \
    cd /tmp/sbt-preload && \
    printf 'sbt.version=%s\n' "$SBT_VERSION" > build.properties && \
    mkdir -p project && \
    mv build.properties project/build.properties && \
    printf 'scalaVersion := "%s"\n' "$SCALA_VERSION" > build.sbt && \
    sbt sbtVersion scalaVersion update && \
    cd / && rm -rf /tmp/sbt-preload