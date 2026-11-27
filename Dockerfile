# Imagen de la API para producción (Render u otro host con Docker).
# Los tests no corren acá: necesitan Docker (Testcontainers). Correlos antes con ./mvnw test.

FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
# capa de dependencias: solo se rehace si cambia el pom
RUN ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B package -DskipTests && cp target/fooda-api-*.jar app.jar

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system --uid 1001 app
COPY --from=build /app/app.jar app.jar
USER app
# el heap sigue al límite de memoria del contenedor; sin memoria, que reinicie en vez de quedar colgado
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
