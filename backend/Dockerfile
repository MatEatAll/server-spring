#도커 컨테이너 빌드용
FROM openjdk:17-jdk-slim

COPY build/libs/*.jar app.jar

ENTRYPOINT ["java", "-jar", "/app.jar"]