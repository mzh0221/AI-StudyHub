FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -B -DskipTests package
FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache tesseract-ocr tesseract-ocr-data-chi_sim tesseract-ocr-data-eng fontconfig ttf-dejavu
RUN addgroup -S studyhub && adduser -S studyhub -G studyhub && mkdir -p /app/data/uploads && chown -R studyhub:studyhub /app
WORKDIR /app
COPY --from=build /build/target/backend-*.jar app.jar
USER studyhub
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70"
ENTRYPOINT ["java","-jar","app.jar"]
