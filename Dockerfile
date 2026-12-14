# ---------- 1. Сборка jar ----------
FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /build

# сначала только pom.xml, чтобы зависимости кэшировались отдельным слоем
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
# тесты в образе не запускаем: интеграционным нужен Docker (Testcontainers)
RUN mvn -B -q -DskipTests package

# ---------- 2. Лёгкий образ для запуска ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

RUN useradd --system --uid 1001 tradify \
    && mkdir -p /app/uploads \
    && chown -R tradify /app
USER tradify

COPY --from=build /build/target/tradify-*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
