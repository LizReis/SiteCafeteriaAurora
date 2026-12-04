# Compilação: JDK 21 e Maven Wrapper versionado no repositório.
FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw
COPY src/main/ src/main/
# Os testes são executados pelo workflow de CI; não repeti-los no build da imagem.
RUN ./mvnw -B -ntp -Dmaven.test.skip=true package

# Execução: somente JRE e artefato empacotado.
FROM eclipse-temurin:21-jre-jammy AS runtime
WORKDIR /app
RUN groupadd --gid 10001 aurora && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin aurora
COPY --from=build --chown=10001:10001 /app/target/cafe-aurora-0.0.1-SNAPSHOT.jar /app/app.jar
USER 10001:10001
ENV SPRING_PROFILES_ACTIVE=demo PORT=8080
EXPOSE 8080
# Limita o heap em relação à memória do contêiner, deixando espaço para JVM, threads e bibliotecas.
ENTRYPOINT ["java","-XX:MaxRAMPercentage=45.0","-XX:InitialRAMPercentage=10.0","-XX:+ExitOnOutOfMemoryError","-Djava.awt.headless=true","-jar","/app/app.jar"]
