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
# -Djava.net.preferIPv4Stack=true: ép JVM chỉ dùng IPv4 — nghi ngờ chính của lỗi "SSL error:
# Remote host terminated the handshake"/"EOF: SSL peer shut down incorrectly" khi nối Supabase
# pooler từ Render: container có thể phân giải host pooler ra IPv6 (mạng IPv6 egress của Render
# không ổn định), khiến TCP "tưởng" kết nối được nhưng gói tin TLS bị rớt giữa chừng.
# -Djdk.tls.client.protocols=TLSv1.2: thử trước đó, không phải nguyên nhân (đã xác nhận qua log),
# vẫn giữ lại vì vô hại.
ENTRYPOINT ["java", "-Djava.net.preferIPv4Stack=true", "-Djdk.tls.client.protocols=TLSv1.2", "-jar", "app.jar"]
