#서버 배포 테스트
FROM openjdk:17-jdk-slim

COPY build/libs/*.jar app.jar

ENTRYPOINT ["java", "-jar", "/app.jar"]