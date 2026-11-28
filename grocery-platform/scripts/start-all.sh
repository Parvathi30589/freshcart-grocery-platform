#!/usr/bin/env bash
# Starts the whole platform in the right order (each service in the background; logs in ./logs).
# Usage:  DB_PASSWORD=yourpassword ./scripts/start-all.sh
set -e
cd "$(dirname "$0")/.."
mkdir -p logs
mvn -q clean install -DskipTests

start() {  # name, wait-seconds
  echo ">> starting $1"
  (cd "$1" && nohup mvn -q spring-boot:run > "../logs/$1.log" 2>&1 &)
  sleep "$2"
}
start eureka-server 15
start config-server 12
start user-service 5
start product-service 5
start inventory-service 5
start order-service 5
start api-gateway 10
echo "All started. Eureka: http://localhost:8761   UI: http://localhost:8080/index.html"
