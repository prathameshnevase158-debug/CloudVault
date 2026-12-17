#!/usr/bin/env bash
set -a
[ -f .env ] && source .env
set +a
bash ./mvnw spring-boot:run
