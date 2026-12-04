# 1단계: 빌드
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app

# 의존성 먼저 받아 두면 소스만 바뀔 때 이 층을 캐시로 재사용한다
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon > /dev/null

COPY src src
RUN ./gradlew bootJar --no-daemon -x test

# 2단계: 실행 (JDK 없이 JRE만)
FROM eclipse-temurin:17-jre
WORKDIR /app

# root가 아닌 사용자로 실행
RUN groupadd --system app && useradd --system --gid app app
COPY --from=build /app/build/libs/*.jar app.jar
USER app

# 컨테이너 메모리 한도의 65%를 힙으로 쓴다 (Pod limit 600Mi → 약 390MB)
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65"

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
