#!/usr/bin/env bash
# Spring Boot 프로젝트에서 OpenAPI 스펙(JSON)을 생성합니다.
# 사용법: gen-openapi-spec.sh <저장소 디렉터리> <출력 파일 절대경로>
#   PROJECT_DIR: 저장소 안의 Gradle 프로젝트 위치 (예: backend)
#
# OpenApiSpecExportTest가 /v3/api-docs 응답을 OPENAPI_OUTPUT 경로에 저장합니다.
set -euo pipefail

project_dir="$1/${PROJECT_DIR:-.}"
out="$2"
test_class="${SPEC_TEST_CLASS:-OpenApiSpecExportTest}"

cd "$project_dir"
rm -f "$out"
export OPENAPI_OUTPUT="$out"

if [ -f ./gradlew ]; then
  chmod +x ./gradlew
  test_task="${GRADLE_TEST_TASK:-test}"
  # ":api:test" -> ":api:cleanTest" (캐시 때문에 테스트가 건너뛰어지지 않도록)
  clean_task="${test_task%test}cleanTest"
  ./gradlew --no-daemon -q "$clean_task" "$test_task" --tests "*${test_class}"
elif [ -f ./mvnw ] || command -v mvn >/dev/null; then
  mvn_cmd="mvn"
  if [ -f ./mvnw ]; then chmod +x ./mvnw; mvn_cmd="./mvnw"; fi
  "$mvn_cmd" -q -B test -Dtest="$test_class" -Dsurefire.failIfNoSpecifiedTests=false
else
  echo "Gradle/Maven 빌드 파일을 찾을 수 없습니다: $project_dir" >&2
  exit 1
fi

if [ ! -s "$out" ]; then
  echo "스펙 파일이 생성되지 않았습니다: $out" >&2
  exit 1
fi
echo "OpenAPI 스펙 생성 완료: $out"
