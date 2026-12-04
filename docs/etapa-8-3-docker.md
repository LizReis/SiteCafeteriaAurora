# Etapa 8.3 — Docker e preparação para hospedagem

## Objetivo
Empacotar o monólito Spring Boot/Thymeleaf com Java 21 e manter PostgreSQL externo. Nenhuma mudança de arquitetura, nenhum serviço público criado e nenhuma credencial de produção no Git.

## Imagem
Dockerfile multi-stage: JDK 21 compila o JAR com Maven Wrapper; JRE 21 executa somente o artefato. A imagem usa usuário sem root (UID 10001), perfil demo por padrão e porta PORT configurável. .dockerignore limita o contexto aos arquivos de compilação. O heap tem alvo máximo de 45% da memória do contêiner; o Tomcat tem até 30 threads e 2 ociosas mínimas. Esses valores são iniciais e devem ser avaliados na hospedagem. A imagem não contém credenciais do Neon ou do administrador.

## Variáveis em execução
SPRING_PROFILES_ACTIVE=demo (padrão da imagem), PORT (padrão 8080), CAFE_DB_URL, CAFE_DB_USER, CAFE_DB_PASSWORD, CAFE_ADMIN_USERNAME (opcional), CAFE_ADMIN_PASSWORD (obrigatória). A URL deve usar TLS com verificação de certificado em Neon. Não passar segredos como argumentos de build.

## Disponibilidade
GET /healthz devolve HTTP 200 e status UP somente quando a aplicação demo está em ReadinessState.ACCEPTING_TRAFFIC, após concluir os runners de inicialização. Antes disso, quando o servidor HTTP já estiver disponível, devolve 503 e status STARTING. Não verifica conectividade contínua ao banco: evita que sondagens de saúde mantenham o banco serverless ativo. A inicialização exige migração e validação de esquema bem-sucedidas. O teste de fumaça verifica páginas que consultam o banco.

## CI
Após os 321 testes JUnit, constrói a imagem e executa um contêiner com 512 MiB, PostgreSQL novo e separado do banco de testes, credenciais exclusivamente fictícias, perfil demo ativado pela configuração da imagem. Valida healthcheck, catálogo, checkout, Pix disponível, UID sem root e proteção administrativa. Registra estatísticas de memória no instante da verificação e remove o contêiner. Não repete JUnit dentro do Dockerfile. Não publica imagem em registry. A validação real de build/execução está pendente até a próxima execução do Actions.

## Próximo passo
Após aprovação, configurar um projeto PostgreSQL no Neon e o serviço Docker no Render. Validar TLS, persistência, memória sob carga, navegação, proxies e limites do plano antes de vincular ao portfólio. O limite de memória de 512 MiB é uma simulação, não garantia de desempenho no Render.

## Primeira execução e ajuste de prontidão
[Execução 47239444505](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47239444505): 321 testes aprovados; imagem construída; Spring iniciou em 7,48 s com demo + postgres, Flyway V1/V2 aplicadas, sem OOM. O smoke test terminou com código 1 sem indicar a asserção. Não foi possível determinar a asserção exata. Identificou-se risco de corrida entre disponibilidade HTTP e carga inicial (CommandLineRunner). /healthz passa a usar ReadinessState.ACCEPTING_TRAFFIC, respondendo 503 enquanto não pronto, sem consulta extra ao banco. O script registra cada verificação e mensagens de erro específicas, mantém todas as verificações e usa marcador estrutural da home independente de codificação. Validação pendente.

## Segunda validação com a correção de prontidão
[Execução 47242002412](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47242002412): 321 testes aprovados, build Docker aprovado, prontidão, UID, home, catálogo, checkout e Pix aprovados. O curl sem Accept HTML recebeu 401 em /admin, embora o contrato de navegação HTML testado em AdminIntegracaoTests exija 302 para /admin/login com Accept: text/html. Ajustado somente o smoke test: solicita HTML explicitamente, exige redirecionamento e destino correto, e solicita JSON na API, mantendo 401 obrigatório. Segurança da aplicação inalterada. Nova validação pendente.
