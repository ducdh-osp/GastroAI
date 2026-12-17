# Chỉ dùng để build/deploy BE lên Render — KHÔNG dùng cho dev local (vẫn chạy
# ./mvnw spring-boot:run như cũ). Render không có buildpack Java/Maven "native"
# như Node/Python nên bắt buộc cần Dockerfile để build image.

# Stage 1: build jar bằng Maven + JDK 21
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q clean package -DskipTests

# Stage 2: image chạy chỉ cần JRE, không cần Maven/JDK đầy đủ
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
