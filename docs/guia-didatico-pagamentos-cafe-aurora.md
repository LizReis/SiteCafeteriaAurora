# Guia de pagamentos do Café Aurora

## 1. Dois estados para cada pedido

Imagine uma entrega já em preparo. Se o cliente pretende pagar com cartão ao receber, a cozinha pode continuar e o pagamento segue pendente. No Pix demonstrativo, a cozinha espera a confirmação simulada para iniciar. Em ambos os casos, concluir um pedido novo exige pagamento confirmado. Os enums `StatusPedido` e `StatusPagamento` representam essas duas decisões.

## 2. Do checkout ao pedido

`finalizar-pedido.html` exibe as formas permitidas. `finalizar-pedido.js` busca a cotação e envia os itens, atendimento, método e contato ao checkout. Ao selecionar dinheiro, o cliente pode preencher `trocoPara`. Para uma compra de R$ 25,00 com R$ 50,00 em dinheiro, o pedido continua valendo R$ 25,00 e o troco é R$ 25,00. O backend usa o preço oficial para essa conta.

## 3. Entrada HTTP

`PedidoController.criar` recebe `POST /api/pedidos`, valida `PedidoRequest` e encaminha a chave do cabeçalho `Idempotency-Key` ao serviço. A resposta indica onde consultar o pedido. `PedidoController.consultar` usa a referência pública em `GET /api/pedidos/consulta/{referencia}`. `tentarPix` aceita o POST com CSRF na mesma URL, acrescida de `/pix`, para gerar uma nova tentativa elegível.

## 4. Regras no serviço e no pedido

`PedidoService.criar` recalcula o pedido a partir dos produtos e da cotação. `Pedido.iniciarControleFinanceiro` valida o troco. `PagamentoService.iniciar` cria Pix somente em modo demonstrativo autorizado. `Pedido.proximosStatus` filtra as transições operacionais, e `alterarStatus` aplica esse mesmo filtro, mesmo que a requisição seja enviada diretamente.

## 5. Entidades e relacionamentos

Um `Pedido` tem zero ou mais registros `CobrancaPix`, um por tentativa. O pagamento presencial dispensa uma cobrança Pix. Tanto o Pix como os pagamentos presenciais produzem `EventoFinanceiro`, ligado ao pedido. Eventos relacionados ao Pix também apontam para a cobrança correspondente. `HistoricoStatusPedido` permanece como trilha do atendimento.

## 6. H2 e compatibilidade

`CobrancaPixRepository` consulta tentativas e identifica cobranças vencidas ou elegíveis. `EventoFinanceiroRepository` consulta registros em ordem de data e ID. As colunas de controle e troco em `Pedido` são opcionais no esquema para aceitar registros antigos. Um pedido com histórico financeiro indisponível é identificado no painel administrativo.

## 7. Pix demonstrativo e expiração

`PixDemoGateway.criar` recebe uma referência gerada localmente, o valor do pedido e os prazos. `PixAgendador.verificar` chama `PagamentoService.reconciliar` para itens elegíveis. O serviço verifica primeiro a expiração, depois confere o resultado simulado com a cobrança e o pedido antes de confirmar. Por padrão, a aprovação fica elegível após 20 segundos e a expiração ocorre após cinco minutos. Se a aprovação estiver desligada ou o processo voltar depois do prazo, a cobrança pode expirar. O cliente pode tentar de novo dentro dos limites configurados.

## 8. Confirmação presencial

`AdminPainelController.confirmarPagamento` recebe o POST do botão em `admin/pedido.html` e encaminha o nome da pessoa autenticada. `PagamentoService.confirmarPresencial` atualiza o pagamento e grava o horário e o responsável no histórico. Um recebimento confirmado e depois cancelado gera uma pendência de devolução que deve ser avaliada pela administração.

## 9. Transações e proteção

Os serviços usam transações de banco. `PedidoRepository.buscarParaAtualizarStatus` e a busca por referência com lock impedem que duas operações financeiras ou operacionais mudem simultaneamente o mesmo pedido. Restrições únicas servem de segunda barreira para cobrança ativa, número de tentativa e evento. A chave de idempotência original evita repetir um checkout. Spring Security protege as telas administrativas por papel e verifica os tokens CSRF nos POSTs.

## 10. Acompanhamento incremental

`pedido-confirmado.js` reutiliza a consulta periódica de 15 segundos. `applyStatus` só altera o acompanhamento operacional quando necessário. `renderPayment` compara os textos e estados da seção financeira e atualiza somente os elementos alterados. Se o Pix confirmar com o pedido ainda recebido, o status financeiro muda sem fechar os detalhes ou reiniciar as animações. A mesma rotina de polling trata falhas, aba oculta e pedidos terminais.

## 11. Como os testes exercitam essas regras

`PagamentoIntegracaoTests` usa H2 em memória e um relógio controlável. Avançar o relógio é suficiente para testar a fronteira de expiração e o atraso de aprovação. Os testes concorrentes chamam o serviço sobre o mesmo pedido e verificam o estado e a contagem dos eventos. `PixConfigTest` verifica o modo padrão, o modo permitido e a inicialização inválida. `scripts/test-pagamentos.cjs` usa Chromium e um H2 temporário para exercitar checkout, acompanhamento e painel, incluindo a recuperação após reinício do processo.

## 12. Caminho para integração real

O contrato `PixGateway` é o ponto de adaptação para um provedor. Para operar valores reais, é necessário validar as operações documentadas, usar credenciais seguras, conferir notificações e resultados diretamente com o provedor e tratar falhas entre transações locais e chamadas externas. Cartão online exige um projeto separado com tokenização pelo provedor, controles de segurança e conformidade. O checkout desta etapa registra cartão presencial.
