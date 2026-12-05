# Café Aurora ☕

Aplicação web full stack demonstrativa para portfólio, com cardápios digitais, carrinho, pedidos, acompanhamento, pagamentos fictícios e gestão administrativa.

**[Acessar demonstração online](https://cafe-aurora-p8my.onrender.com)**

Não é uma cafeteria em operação: pedidos, pagamentos, localização e horários são demonstrativos. Não informe dados pessoais reais. O serviço gratuito pode demorar a responder após inatividade.

## Tecnologias e arquitetura

Java 21, Spring Boot 4.1.1, Spring MVC, Spring Data JPA/Hibernate, Spring Security, Thymeleaf, HTML, CSS e JavaScript. H2 para desenvolvimento local; PostgreSQL 17 no Neon para demonstração pública, Flyway para migrações e HikariCP para conexões. Docker multi-stage executado no Render. Frontend e backend permanecem no mesmo serviço.

## Funcionalidades

- Catálogo de cafés, drinks e comidas, carrinho e cotação oficial do pedido.
- Entrega ou retirada, pedidos idempotentes e acompanhamento por referência pública.
- Pix exclusivamente simulado, confirmação de pagamento presencial e histórico de status/pagamentos.
- Confirmação de recebimento e avaliação por pedido concluído, com foto opcional e moderação.
- Área administrativa protegida para categorias, produtos, pedidos e avaliações.
- Interface responsiva e animações.

## Executar localmente

Requisitos: JDK 21 e Git. Maven Wrapper incluído.

Linux / Codespaces:

```bash
git clone https://github.com/LizReis/SiteCafeteriaAurora.git
cd SiteCafeteriaAurora
# Defina uma senha privada na variável CAFE_ADMIN_PASSWORD antes de iniciar.
export CAFE_PIX_MODO=DEMONSTRACAO
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Windows / PowerShell (na pasta do projeto):

```powershell
# Defina uma senha privada em CAFE_ADMIN_PASSWORD antes de iniciar.
$env:CAFE_PIX_MODO = "DEMONSTRACAO"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Acesse http://localhost:8080. O perfil dev usa H2 local e insere o catálogo inicial quando vazio. O login administrativo está em /admin/login; o usuário padrão é admin, configurável por CAFE_ADMIN_USERNAME. A senha não tem valor padrão e deve ser definida no ambiente. Não versione credenciais. O Pix pode ser omitido para execução sem simulação.

## Hospedagem demonstrativa

O Dockerfile utiliza Java 21 e inicia o perfil demo (grupo que ativa postgres). Configure no serviço, nunca no Git:

| Variável | Finalidade |
| --- | --- |
| SPRING_PROFILES_ACTIVE | demo |
| CAFE_DB_URL | URL JDBC direta do PostgreSQL com TLS e validação de certificado |
| CAFE_DB_USER | Usuário do banco |
| CAFE_DB_PASSWORD | Senha do banco |
| CAFE_ADMIN_USERNAME | Nome do administrador (opcional) |
| CAFE_ADMIN_PASSWORD | Senha exclusiva, mínimo de 16 caracteres e máximo de 72 bytes |
| PORT | Porta fornecida pela hospedagem |

O Flyway cria/atualiza o esquema na inicialização e o Hibernate valida a estrutura. Use um banco dedicado. A rota /healthz informa prontidão HTTP sem consulta periódica ao banco. Não execute testes contra o banco publicado.

O perfil demo preenche e normaliza dados fictícios no checkout, protege sessão por HTTPS, limita requisições e capacidade de pedidos/fotos e mantém moderação de avaliações. Limites operacionais não garantem ausência de abuso nem de custos; acompanhe os recursos da hospedagem. Não há cobrança real nem acesso administrativo público de demonstração. O plano gratuito pode suspender a instância por inatividade.

## Testes

```bash
./mvnw verify
```

No Windows: `.\mvnw.cmd verify`. A regressão padrão usa H2; testes PostgreSQL são opt-in e exigem um banco descartável. O GitHub Actions executa regressão H2, integração PostgreSQL e smoke test Docker com 512 MiB. A última versão aprovada antes da integração em 04/12/2026 executou 321 testes, sem falhas, erros ou ignorados, além da validação do contêiner.

[Execução aprovada](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47430143657).

## Documentação

- [Cardápios](docs/etapa-1-cardapios.md)
- [Pedidos](docs/etapa-2-pedidos.md)
- [Revisão de testes](docs/etapa-4-revisao-testes-backend.md)
- [Avaliações](docs/etapa-5-avaliacoes-reais.md)
- [Pagamentos simulados](docs/etapa-7-pagamentos-sandbox.md)
- [Guia didático de pagamentos](docs/guia-didatico-pagamentos-cafe-aurora.md)
- [PostgreSQL e Flyway](docs/etapa-8-1-postgresql.md)
- [Perfil demonstrativo e segurança](docs/etapa-8-2-perfil-demo.md)
- [Docker e hospedagem](docs/etapa-8-3-docker.md)

A documentação por etapa é histórica; os comportamentos evoluíram nas etapas posteriores. A demonstração foi validada pela responsável em 04/12/2026, incluindo os ajustes visuais finais. A integração à main preservou o backup `backup-main-antes-etapa-8-20261204`.
