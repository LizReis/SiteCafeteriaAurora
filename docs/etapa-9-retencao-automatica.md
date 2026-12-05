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

Testes novos no PostgreSQL descartável: remoção com avaliação e foto, Pix, itens e históricos; rollback integral inclusive OID; preservação de outro pedido e catálogo; idempotência de exclusão; pedido sem foto/avaliação; recusa sem transação. Teste H2 verifica ausência do componente. Resultados pendentes.

## Próximas etapas
A seleção de elegibilidade e revalidação deverão ocorrer na mesma transação e com ordem consistente de locks; moderação deverá compartilhar lock com manutenção, incluindo serialização do ranking. Não chamar a primitiva a partir de contexto JPA com alterações não sincronizadas. Definir última atividade com datas persistidas de status e pagamento, sem consultas públicas prolongarem retenção. Testar concorrência e expiração; confirmar comportamento de recuperação de espaço do PostgreSQL. Nenhum dado do Neon publicado será usado em testes.
