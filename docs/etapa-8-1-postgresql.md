# Etapa 8.1 — PostgreSQL

## Escopo
Mantém Spring Boot, Thymeleaf e H2 local. Adiciona o perfil `postgres`, o driver pgJDBC e migrações Flyway para um banco novo. Não publica serviços, não habilita Pix no perfil externo e não transfere dados locais. A carga inicial reutiliza o catálogo de desenvolvimento (6 categorias, 9 produtos), somente quando ambos estiverem vazios.

## Conexão
O Maven usa a versão do driver gerenciada pelo Spring Boot. O perfil `postgres` configura o DataSource com `CAFE_DB_URL`, `CAFE_DB_USER` e `CAFE_DB_PASSWORD`. HikariCP reutiliza até quatro conexões. Flyway executa a migração V1; Hibernate valida o esquema e Spring Data JPA mantém as operações dos repositórios. O H2 continua com a configuração anterior e Flyway desabilitado.

Use uma URL direta JDBC e TLS validado para a hospedagem, sem usuário ou senha na URL. Exemplo de formato (host fictício):
```
jdbc:postgresql://host.neon.tech:5432/cafeaurora?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory
```
Não publique credenciais no Git. Não combine o perfil postgres com dev. Ainda não habilite acesso público: o perfil demo, política de dados fictícios, Docker e configuração do provedor são etapas posteriores.

## Esquema
V1 define tabelas, chaves, índices e restrições conforme as entidades atuais. Não altera H2. `ddl-auto=validate` impede que Hibernate altere o esquema externo automaticamente. Flyway não faz baseline automático e não permite clean. Novas alterações devem ser V2, V3 etc.

A foto mantém o mapeamento @Lob byte[] existente: BLOB no H2 e OID no PostgreSQL. A gravação e a leitura são transacionais. Se for introduzida exclusão de fotos, tratar também a remoção dos Large Objects, evitando objetos órfãos. Uma mudança futura para bytea deve incluir migração específica.

## Validação pendente
Não houve execução independente neste ambiente: não há acesso de rede para clonar/baixar dependências nem servidor PostgreSQL local. O teste de integração opt-in usa banco real e dedicado, recém-criado, descartável. Nunca execute em banco do portfólio. Exemplo de configuração local:
```bash
export CAFE_POSTGRES_TEST=true
export CAFE_TEST_DB_URL=jdbc:postgresql://localhost:5432/aurora_test
export CAFE_TEST_DB_USER=aurora_test
# Defina CAFE_TEST_DB_PASSWORD no ambiente, sem versionar.
./mvnw -Dtest=PostgresIntegracaoTests test
unset CAFE_POSTGRES_TEST CAFE_TEST_DB_URL CAFE_TEST_DB_USER CAFE_TEST_DB_PASSWORD
./mvnw verify
```
O teste verifica migração, catálogo inicial, idempotência, pedido, pagamento presencial, histórico e foto de avaliação. O Pix ainda deve ser validado no perfil de demonstração posterior. Não declarar compatibilidade completa até a execução real da regressão e dos testes PostgreSQL.

## Execução automatizada
O workflow `.github/workflows/validacao-java-postgres.yml` executa uma única chamada Maven verify, com PostgreSQL 17 descartável no GitHub Actions e H2 em memória para os demais testes. As credenciais do contêiner são fictícias e não acessam serviços externos. O resumo exige que o teste PostgreSQL tenha sido executado, e os relatórios JUnit são armazenados por sete dias. A aprovação depende do resultado real do workflow.

## Primeira execução — 03/12/2026
[GitHub Actions 47217854645](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47217854645): 307 testes, 304 aprovações, 3 falhas, 0 erros e 0 ignorados. O teste PostgreSQL completo passou, incluindo migração V1 e foto. As três falhas ocorreram em PaginasCompartilhadasTests, que ainda exigia rodapé nos cardápios individuais, removido intencionalmente no commit d318d95. A correção mantém os oito cenários existentes e separa o contrato das páginas com rodapé do contrato dos cardápios com cabeçalho e retorno, sem rodapé. Nenhum template ou regra de persistência foi modificado. Nova execução integral necessária antes de encerrar a etapa.

## Regressão aprovada — 03/12/2026
[GitHub Actions 47218808349](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47218808349): commit d65ef905d1201d782325f69179ca7fdfb1edb29b, PostgreSQL 17.12, Flyway V1 aplicado, 307 testes executados e aprovados, zero falhas, erros ou ignorados. BUILD SUCCESS. Etapa 8.1 encerrada nos cenários testados.
