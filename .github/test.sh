#!/bin/bash

# Build Docker

docker network create codemc

docker build -t codemc/mariadb src/test/docker/mariadb
docker run -d -p 3306:3306 --name mariadb --network codemc codemc/mariadb

docker build -t codemc/jenkins src/test/docker/jenkins
docker run -d -p 8080:8080 --name jenkins-rest --network codemc codemc/jenkins

docker build -t codemc/nexus src/test/docker/nexus
docker run -d -p 8081:8081 --name nexus-rest --network codemc codemc/nexus

# Reposilite with the CodeMC plugin; manager token "admin" with a random secret.
REPOSILITE_PLUGIN_URL="${REPOSILITE_PLUGIN_URL:-https://repo.codemc.io/repository/codemc/io/codemc/reposilite/codemc-reposilite/1.0.0/codemc-reposilite-1.0.0.jar}"
openssl rand -hex 32 > /tmp/reposilite.secret
docker build -t codemc/reposilite --build-arg PLUGIN_URL="$REPOSILITE_PLUGIN_URL" src/test/docker/reposilite
docker run -d -p 8082:8080 --name reposilite-rest --network codemc \
  -e REPOSILITE_OPTS="--token admin:$(cat /tmp/reposilite.secret)" codemc/reposilite

# Wait for Services

echo "Waiting for MariaDB to be ready..."
until docker exec mariadb mariadb -u root -e "SELECT 1"; do
  sleep 2
done

echo "Waiting for Jenkins to be ready..."
until curl -s "http://localhost:8080" | grep "Dashboard"; do
  sleep 2
done

echo "Waiting for Nexus to be ready..."
until curl -s "http://localhost:8081"; do
  sleep 2
done

echo "Waiting for Reposilite to be ready..."
until curl -s -f "http://localhost:8082/api/status/instance" -u "admin:$(cat /tmp/reposilite.secret)" > /dev/null; do
  sleep 2
done

# Copy Nexus Password
docker cp nexus-rest:/nexus-data/admin.password /tmp/admin.password