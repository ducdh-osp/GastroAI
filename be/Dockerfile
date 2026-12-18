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
# -Xmx220m -XX:MaxMetaspaceSize=180m: Render free chỉ có 512MB RAM. Lần đầu set 300m/128m để
# tránh "Java heap space" lúc Flyway chạy, nhưng 128m Metaspace lại quá nhỏ cho app có 2
# EntityManagerFactory + Hibernate (sinh nhiều proxy class) + Tomcat + Flyway — tràn
# "OutOfMemoryError: Metaspace" một khi có request thật chạm tới code path chưa load lúc boot
# (vd CMS login đụng tới entity/bean phía MySQL mà patient login không đụng tới). Hạ heap, tăng
# Metaspace để cân lại, cộng -Xss256k (mặc định ~512k-1m/thread) để mỗi thread Tomcat tốn ít
# stack hơn, chừa chỗ cho non-heap/OS trong ngân sách 512MB eo hẹp. -XX:+UseSerialGC: GC tốn ít
# bộ nhớ/CPU hơn, phù hợp container nhỏ (Render free chỉ có 0.1 CPU).
# -Xmx/-XX:MaxMetaspaceSize ở trên vẫn không đủ — Render báo "exceeded its memory limit" và
# tự restart cả container (OOM-kill tầng hệ điều hành, không phải exception JVM như trước), tức
# tổng RAM thực tế (RSS) vượt 512MB dù heap+metaspace đã được giới hạn. Phần vượt ra ngoài
# heap/metaspace: JIT compiler bậc cao (C2) tự học biên dịch các hàm chạy nhiều lần, giữ cả code
# đã biên dịch (code cache) lẫn chính các luồng biên dịch trong bộ nhớ native — có thể tốn thêm
# hàng chục-hàng trăm MB mà không flag nào ở trên khống chế được.
# -XX:TieredStopAtLevel=1: chỉ dùng interpreter + JIT bậc thấp (C1), bỏ hẳn C2 — giảm mạnh bộ nhớ
# native cho JIT, đổi lại tốc độ throughput khi chạy lâu/tải cao sẽ chậm hơn một chút. Chấp nhận
# được vì Render free vốn chỉ có 0.1 CPU, không đủ "nóng máy" để C2 phát huy tác dụng.
# -XX:ReservedCodeCacheSize=64m: C2 tắt nên code cache cần rất ít, giới hạn hẳn để không giữ dư
# vùng nhớ ảo/reserved không cần thiết.
ENTRYPOINT ["java", "-Xmx220m", "-XX:MaxMetaspaceSize=180m", "-Xss256k", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:ReservedCodeCacheSize=64m", "-Djava.net.preferIPv4Stack=true", "-Djdk.tls.client.protocols=TLSv1.2", "-jar", "app.jar"]
