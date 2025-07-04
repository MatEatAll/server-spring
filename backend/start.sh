./gradlew clean build -x test

docker network inspect webnet >/dev/null 2>&1 || docker network create webnet

docker-compose down

docker-compose up --build -d