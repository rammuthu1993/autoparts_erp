#!/usr/bin/env bash
set -euo pipefail

if [ "${SPRING_PROFILES_ACTIVE:-}" != "prod" ]; then
  echo "ERROR: SPRING_PROFILES_ACTIVE must be 'prod' (current: '${SPRING_PROFILES_ACTIVE:-unset}')." >&2
  exit 1
fi

REQUIRED_VARS=(
  DB_URL
  DB_USERNAME
  DB_PASSWORD
  FLYWAY_DB_USERNAME
  FLYWAY_DB_PASSWORD
  AI_TOOL_DB_URL
  AI_TOOL_DB_USERNAME
  AI_TOOL_DB_PASSWORD
  JWT_SECRET
  SARVAM_API_KEY
  APP_CORS_ALLOWED_ORIGINS
)

for var_name in "${REQUIRED_VARS[@]}"; do
  if [ -z "${!var_name:-}" ]; then
    echo "ERROR: Missing mandatory production environment variable: $var_name" >&2
    exit 1
  fi
done

if [ "$DB_USERNAME" = "$FLYWAY_DB_USERNAME" ]; then
  echo "ERROR: DB_USERNAME and FLYWAY_DB_USERNAME must use separate database accounts." >&2
  exit 1
fi

JAR_PATH=$(find "$(dirname "$0")/../target" -maxdepth 1 -name '*.jar' ! -name '*.original' | head -n 1)
if [ -z "$JAR_PATH" ]; then
  echo "ERROR: No executable JAR found in target/. Run 'mvn -DskipTests package' first." >&2
  exit 1
fi

exec java -jar "$JAR_PATH" --spring.profiles.active=prod
