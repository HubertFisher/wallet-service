FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/main/ src/main/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp package -Dmaven.test.skip=true
RUN cp target/*.jar wallet-service.jar \
    && java -Djarmode=tools -jar wallet-service.jar extract --layers --destination extracted

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S wallet && adduser -S wallet -G wallet
# Ordered from least to most frequently changed so that a code change rebuilds only the last layer
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
USER wallet
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "wallet-service.jar"]
