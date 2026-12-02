# Etapa 7 — Pagamentos demonstrativos e presenciais

## Regras e arquitetura

O checkout continua usando cotação oficial e chave de idempotência. O `PedidoService` calcula o total com os preços e a taxa no servidor, valida o troco e grava pedido, cobrança Pix inicial e históricos na mesma transação. Todo pedido que passa pelo checkout desta etapa começa como `RECEBIDO/PENDENTE`.

| Método | Com pagamento pendente | Confirmação |
| --- | --- | --- |
| Pix demonstrativo | Permanece em Recebido, com cancelamento disponível | Simulador no servidor |
| Crédito, débito ou dinheiro presencial | Entrega pode chegar a Em entrega. Retirada pode chegar a Pronto | Administração autenticada |
| Todos | Conclusão exige pagamento confirmado para pedidos novos | A confirmação só altera a situação financeira |

O cancelamento permanece disponível em Recebido, Em preparo e Pronto. Uma cobrança Pix ativa se torna cancelada. Se já houve confirmação, o status financeiro fica `CONFIRMADO` e a administração recebe um aviso de devolução pendente. A etapa registra a pendência sem movimentação financeira ou alteração para `ESTORNADO`.

`CobrancaPix` guarda referência aleatória de 43 caracteres, tentativa, valor `BigDecimal`, moeda BRL, gateway, identificador externo, estado e datas UTC de criação, expiração, confirmação e elegibilidade para aprovação. Os estados são `AGUARDANDO`, `CONFIRMADA`, `EXPIRADA`, `CANCELADA` e `FALHA`. A nova tentativa mantém o mesmo pedido. É oferecida quando a tentativa anterior expira ou falha, com intervalo e quantidade limitados.

`EventoFinanceiro` tem vínculo com o pedido e, quando aplicável, com a cobrança. Registra criação, confirmação, expiração, cancelamento, falha, recebimento presencial e devolução pendente. A administração vê os estados anterior e novo, origem, horário UTC e responsável administrativo, em ordem de ocorrência e ID. O histórico financeiro é separado de `HistoricoStatusPedido`.

O troco é opcional para dinheiro. O valor informado deve estar entre o total e R$ 99.999.999,99, com até duas casas decimais. A diferença é calculada sobre o total persistido. Crédito e débito são presenciais e o formulário somente coleta dados do pedido.

## Simulador e integração externa

`PixGateway` define criação, consulta e conversão do resultado para os estados internos. `PixDemoGateway` cria a cobrança local. Na página de acompanhamento, o texto demonstrativo é propositalmente incompatível com Pix EMV. O processamento ocorre em `PixAgendador` e `PagamentoService.reconciliar`. Uma cobrança elegível pode ser reconciliada após reinício, com prioridade para expiração quando o prazo já venceu.

As três páginas oficiais do Mercado Pago indicadas no escopo retornaram HTTP 403 no proxy desta instância. As operações e limitações do sandbox externo permanecem sem validação. Esta implementação usa apenas simulação local. Os testes de divergência substituem a resposta do gateway com Mockito. Nenhum teste se comunica com um provedor. [Teste de Pix](https://www.mercadopago.com.br/developers/pt/docs/checkout-api-orders/integration-test/pix) · [Integração Pix](https://www.mercadopago.com.br/developers/pt/docs/checkout-api-orders/payment-integration/websites/pix) · [Notificações](https://www.mercadopago.com.br/developers/pt/docs/checkout-api-orders/notifications).

Uma integração posterior precisa verificar a disponibilidade das operações e credenciais de teste e validar o contrato do provedor antes de criar um adaptador. Uma notificação deve ter autenticidade verificada e levar a uma consulta autenticada do pagamento, com conferência de referência, vínculo, identificador, moeda e valor. O processamento precisa ser transacional e idempotente. A aplicação atual oferece somente criação de nova tentativa como ação Pix pública.

## Segurança, concorrência e registros anteriores

- Consulta e nova tentativa são protegidas pela referência pública de 43 caracteres. O POST exige CSRF. A resposta financeira usa `Cache-Control: no-store` e omite referência da cobrança, identificador externo, histórico e responsáveis. As rotas administrativas exigem sessão com papel ADMIN e os formulários usam CSRF.
- Alterações financeiras e operacionais pegam o mesmo lock pessimista sobre o pedido. A restrição única sobre o pedido ativo impede duas cobranças ativas no banco, e a combinação pedido e tentativa é única. Cada evento tem chave única. Status, cobrança e evento são atualizados na mesma transação.
- O H2 recebe duas novas tabelas e duas colunas opcionais em pedidos. `controleFinanceiro` identifica pedidos novos. Pedidos antigos preservam as transições já existentes e o painel indica a ausência do histórico anterior. Nenhum dado histórico foi preenchido retroativamente.
- O serviço verifica o último estado sob o lock. Cobranças encerradas e pedidos terminais não podem ser confirmados por um processamento atrasado ou duplicado.

## Configuração e execução

```bash
export CAFE_PIX_MODO=DEMONSTRACAO
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Defina `CAFE_ADMIN_PASSWORD` no ambiente do processo para acessar o painel. O default do Pix é `DESATIVADO`, inclusive em `dev`. A demonstração exige somente perfis ativos do conjunto `dev` e `test`. O modo demonstrativo com qualquer outro perfil, inclusive junto com `dev`, causa erro na inicialização.

| Propriedade | Padrão | Efeito |
| --- | --- | --- |
| `cafe.pix.modo` | `DESATIVADO` | Oculta Pix e rejeita novas seleções |
| `cafe.pix.aprovacao-automatica` | `true` | Agenda aprovação em cobranças novas. Se desativada, cobranças aguardam até expirar |
| `cafe.pix.atraso` | `20s` | Tempo até elegibilidade para aprovação |
| `cafe.pix.expiracao` | `5m` | Prazo máximo por tentativa |
| `cafe.pix.intervalo` | `30s` | Tempo mínimo entre criações |
| `cafe.pix.max-tentativas` | `3` | Limite de tentativas por pedido |
| `cafe.pix.verificacao-ms` | `1000` | Intervalo mínimo entre execuções do agendador |
| `cafe.pix.agendador` | `true` | Permite pausar a reconciliação em testes controlados |

## Regressão e entrega

O build e os testes usam JDK 21. O Chromium e o Playwright são necessários para os roteiros de navegador. Os roteiros iniciam cópias locais do aplicativo e usam bancos e credenciais exclusivos da execução.

```bash
./mvnw verify
for roteiro in acompanhamento avaliacoes pedidos cardapios pagamentos; do
    node "scripts/test-$roteiro.cjs" || exit 1
done
```

Na nuvem, use o helper Maven preparado no onboarding. Para os roteiros, configure `JAVA_HOME` com o JDK 21 e, se necessário, `CHROMIUM_PATH`. Configure `MAVEN_USER_HOME` quando o cache Maven estiver fora de `~/.m2`, pois o roteiro de pedidos localiza nele o JAR do H2. O diagnóstico de falhas intermitentes do carrossel permanece no roteiro de avaliações.

Branch de trabalho `etapa-7-pagamentos-sandbox`, baseada em `92db4878b75a8c6f20fa492cf3d286350c41ac9c` de `origin/main`.

O arquivo de desenvolvimento já estava aberto pelo servidor do onboarding. O DevTools recarregou o aplicativo durante a compilação e o Hibernate aplicou o esquema aditivo nesse arquivo. O processo foi encerrado e a inspeção em cópia somente leitura encontrou nove produtos, seis categorias e nenhum pedido, avaliação, cobrança ou evento financeiro. O checksum do arquivo mudou em relação ao início da etapa. O checksum após o encerramento foi registrado para verificar que a regressão de navegador, executada somente em H2 temporário, não volte a alterar o arquivo.

### Evidências da versão final

- Maven `verify` concluiu com 304 testes, zero falhas, zero erros e zero ignorados. Relatório de console em `/tmp/aurora7-verify-final.log`.
- `test-pagamentos.cjs` passou com Pix automático após reinício, expiração e nova tentativa, dinheiro com troco, débito presencial, recuperação de rede, CSRF, atualização incremental, responsividade e liberação da avaliação após conclusão. Evidências em `/tmp/aurora-pagamentos-xIBZaS`.
- `test-acompanhamento.cjs` passou com 78 verificações. Evidências em `/tmp/aurora-acompanhamento-uyOBfe`.
- `test-avaliacoes.cjs` passou, incluindo os cenários de carrossel e o diagnóstico existente. Evidências em `/tmp/aurora-avaliacoes-m1Vtvt`.
- `test-pedidos.cjs` passou com entrega, retirada, falhas e conferência por JDBC após reinício. Evidências em `/tmp/aurora-pedidos-zYWPBC`. A primeira execução do roteiro precisou de `MAVEN_USER_HOME` para localizar o H2.
- `test-cardapios.cjs` passou com as três categorias, sacola, edição, responsividade e reinício. Evidências em `/tmp/aurora-functional-TJyYm0`.
- A migração do esquema legado foi exercitada pelo `CompatibilidadeLegadoTests`. Os cenários opcionais de Playwright que dependem de um arquivo legado externo não foram executados.
- O checksum do banco de desenvolvimento permaneceu estável após o encerramento do servidor do onboarding.
