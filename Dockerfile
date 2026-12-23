FROM eclipse-temurin:17-jdk AS build
WORKDIR /app

RUN apt-get update && apt-get install -y curl unzip && \
    curl -sL https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip -o kotlin.zip && \
    unzip kotlin.zip -d /opt && \
    rm kotlin.zip
ENV PATH="/opt/kotlinc/bin:${PATH}"

COPY . .
RUN kotlinc Main.kt -include-runtime -d app.jar

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/app.jar app.jar
CMD ["java", "-jar", "app.jar"]
