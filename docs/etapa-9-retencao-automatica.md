# Etapa 9 — Retenção automática demonstrativa

## 9.0 — Política acordada
- Exclusiva do perfil demo + postgres, sem atingir ambientes reais, dev ou H2.
- Catálogo (categorias, produtos, preços, disponibilidade, imagens) permanente.
- Até dez avaliações aprovadas, ordenadas por criação decrescente e ID decrescente para desempate; preservar seus pedidos e fotos. Moderação manual mantida.
- Pedidos sem avaliação: sete dias da última atividade relevante. Avaliações pendentes: sete dias do envio; rejeitadas: sete dias da rejeição. Remover conjunto pedido/avaliação ao vencer.
- Ao aprovar avaliação, remover excedente aprovado na mesma transação. Manutenção na inicialização e diariamente, com revalidação sob lock. Preservar limites existentes e limpeza de cotações.
- Avisos ao visitante, carrossel de dez avaliações no demo, nenhuma publicação antes dos testes e aceite.

## 9.1 — Primitiva de exclusão
ExclusaoPedidoDemo só existe nos perfis demo e postgres. Exige transação externa (MANDATORY) e ID explícito; não possui endpoint, agendamento, chamada de negócio nem autorização para escolher registros. Adquire lock de linha do pedido, libera Large Object PostgreSQL por lo_unlink, recusa OID compartilhado, exclui fotos, avaliações, eventos financeiros antes de cobranças Pix, históricos, itens e pedido. Não modifica catálogo nem cotações (rotina anterior independente). Retorna false se pedido não existir. Falha reverte conjunto e Large Object.

Testes novos no PostgreSQL descartável: remoção com avaliação e foto, Pix, itens e históricos; rollback integral inclusive OID; preservação de outro pedido e catálogo; idempotência de exclusão; pedido sem foto/avaliação; recusa sem transação. Teste H2 verifica ausência do componente. Validação [47462157485](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47462157485): 324 testes aprovados, incluindo nove PostgreSQL; Docker aprovado.

## 9.2 — Retenção temporal
Pedidos sem avaliação vencem sete dias após a maior data persistida entre criação, histórico de status, eventos financeiros e criação/confirmação Pix. Consultas não renovam prazo. Pendentes vencem sete dias após envio, rejeitadas sete dias após moderação; aprovadas nunca são selecionadas nesta etapa. Rejeitada sem data de moderação é preservada por segurança. Limite inclusivo, UTC, sete períodos de 24h.

Primeiro lote até o próximo ciclo após 60 segundos de inicialização do agendador; lotes de 25, a cada minuto enquanto houver excedente, depois intervalo de 24h em memória. Reinício retoma do banco, sem bloquear a prontidão HTTP. Falhas de exclusão isoladas por pedido; manutenção diária tenta novamente. Seleção inicial seguida de advisory lock transacional (817204,3), lock do pedido e nova consulta de elegibilidade em READ COMMITTED; moderação demo adquire os mesmos locks antes de alterar avaliação. Exclusões em transações independentes. Agendador desativado nos testes de integração por propriedade; não existe em H2. Novos testes de fronteira, última atividade, avaliação aprovada, pendente, rejeitada, preservação do catálogo e repetição. Validação [47464725236](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47464725236): 326 testes aprovados, onze PostgreSQL, Docker aprovado. O primeiro CI falhou apenas na tipagem de dados temporais das fixtures, corrigida sem alteração da regra.

## 9.3 — Ranking das avaliações aprovadas
Limite de dez no demo, ordem por criada_em DESC, id DESC. Aprovação manual sincroniza a alteração JPA (flush), seleciona excedentes sob o lock global já adquirido e usa a primitiva de exclusão na mesma transação. Rejeição ou registro pendente não provoca substituição. Se uma avaliação antiga for aprovada e estiver fora do top dez, ela própria será excedente. Manutenção inicial/diária recupera excedentes legados em lotes de 25, usando o mesmo lock. Consulta pública demo retorna até dez; demais perfis mantêm cinco. Leituras públicas de avaliações e fotos usam snapshot consistente. Novos testes de desempate, rollback da aprovação e da remoção do OID, pendência/rejeição, troca, excedentes legados e repetição. Validação [47465927078](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47465927078): 328 testes aprovados, treze PostgreSQL; Docker aprovado.

## 9.4 — Interface demonstrativa
Carrossel preserva polaroides, cores e animações; até cinco cartões visíveis no desktop, três ou um conforme os breakpoints existentes. Todos os dez acessíveis por setas/indicadores, inicia na avaliação mais recente no demo; fora da janela fica oculto. Fotos carregadas sob demanda pelo navegador. Avisos de retenção no checkout, acompanhamento, formulário de avaliação e moderação; referência não encontrada no demo informa possível remoção e desabilita ações obsoletas. Não presume que todo 404 é expiração. Teste MVC de avisos e dez cartões/indicadores, teste Node do comportamento do carrossel (DOM simulado, não substitui validação visual real). Validação [47466960352](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47466960352): 329 testes JUnit aprovados (14 PostgreSQL), teste Node e Docker aprovados.

## 9.5 — Concorrência e retomada
Testes de três aprovações concorrentes, preservação exata do top dez, aprovação tardia fora do ranking, revalidação após espera real no advisory lock (aprovação e atividade de pedido), manutenção inicial e retomada por nova instância do agendador. Os testes usam PostgreSQL descartável, transações reais, espera observada em pg_locks e limites de tempo. Não alteram as regras de retenção. Teste de agendamento invoca a rotina diretamente, não espera relógio de 24h. Aguardando CI.

## Próximas etapas
Após CI, revisar resultados e obter aceite para publicação. Antes de ativar exclusões no Neon, preservar um backup recuperável do banco (não apenas uma branch Git) e verificar limites e recursos disponíveis. Validar navegação visual e logs do agendador no ambiente publicado. DELETE e lo_unlink liberam registros/objetos para reaproveitamento pelo PostgreSQL, mas o tamanho físico e o armazenamento histórico do provedor podem não cair imediatamente. Nenhum dado do Neon publicado será usado em testes.
