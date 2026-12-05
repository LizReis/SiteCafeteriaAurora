# Etapa 8.2 — Perfil público e segurança (parte 1)

O perfil demo ativa postgres por grupo de perfis e habilita somente o Pix local demonstrativo. Não há integração financeira real. O modo demonstrativo continua permitido nos perfis dev/test e é recusado em prod, postgres sozinho e misturas com demo. O perfil demo exige exatamente demo + postgres; nenhuma configuração dev deve entrar nesse ambiente.

Cookies de sessão Secure, HttpOnly e SameSite=Lax; prazo de inatividade 30 minutos. O administrador continua protegido pela autenticação e CSRF existentes, com senha privada exigida de pelo menos 16 caracteres e até 72 bytes. A porta recebe PORT da hospedagem. H2 console, DevTools e recarga automática desligados. A consulta periódica do simulador ocorre a cada cinco segundos, sem alterar o prazo de aprovação de 20 segundos.

O teste PostgreSQL anteriormente aprovado passa a usar o perfil demo e inclui ciclo de Pix local, confirmação e reconciliação idempotente; o atraso zero é exclusivo do teste. Quatro testes de perfis verificam aceitação e recusas. Execução pendente.

## Antes de disponibilizar publicamente
Ainda não publicar: revisar minimização dos dados pessoais do checkout (dados fictícios preenchidos pelo sistema e não persistir dados pessoais enviados diretamente à API), observações/avaliações, limites de uso público e armazenamento, limpeza das cotações vencidas, tentativas de autenticação, validação HTTPS e testes de navegador. Não conceder acesso administrativo público. Não alterar o fluxo operacional real do ambiente dev. Docker e provedores ainda não configurados.

## Validação da parte 1
[Execução 47220440895](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47220440895): 312 testes aprovados, sem falhas, erros ou ignorados, incluindo os dois cenários PostgreSQL e sete de configuração Pix.

## Parte 2 — minimização no checkout público
DadosDemonstracao centraliza nome, telefone, e-mail reservado example.invalid e endereço fictício. O checkout demo os preenche como somente leitura, desabilita a entrada de observações e alerta que não há pagamento ou entrega real. PedidoService descarta dados de identificação, endereço e observações fornecidos pelo visitante antes de calcular o hash e persistir, inclusive para acesso direto à API; itens, tipo de atendimento, forma de pagamento e troco continuam reais no sentido de simulação. H2/dev e postgres sem demo permanecem inalterados. Avaliação mantém moderação e acrescenta aviso para não enviar informações pessoais, mas ainda exige revisão de limites e conteúdo antes da publicação. Dois testes adicionais verificam o pedido persistido e a renderização do checkout. Validação pendente.

## Validação da parte 2
[Execução 47221362716](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47221362716): 314 testes aprovados, sem falhas, erros ou ignorados. Quatro testes PostgreSQL.

## Parte 3 — limites e manutenção
Filtro exclusivo demo, executado antes da autenticação e controladores. Janelas de um minuto, limites por endereço remoto e global: login 8/30, API Basic 30/120, cotação 40/180, pedido 10/60, avaliação 5/30, consulta de pedido 120/600, outras escritas de pedido 20/120. Responde 429 + Retry-After. Conta tentativas, inclusive válidas; não bloqueia navegação comum. Não lê X-Forwarded-For diretamente. Em proxy compartilhado, os limites por endereço podem ser compartilhados entre visitantes; revisar em hospedagem. Limites em memória, reiniciam com o processo, não são proteção distribuída. O número de endereços por janela é limitado pelo teto global. Limpeza demo a cada 10 minutos remove cotações vencidas há mais de uma hora, não pedidos; índice V2 para expiração. Cinco novos cenários verificam filtro e limpeza real em PostgreSQL. Pendentes: revisão de armazenamento de avaliações e retenção de pedidos, teste de navegador/HTTPS e limites reais no provedor.

## Validação da parte 3
[Execução 47222922038](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47222922038): 319 testes aprovados, sem falhas, erros ou ignorados; Flyway V2 aplicada.

## Parte 4 — capacidade de armazenamento
Somente demo: limite inicial configurável de 2.000 pedidos e 100 fotografias; cada foto recebe limite de 1 MiB na entrada e após recodificação. A interface informa 1 MB no perfil demo e mantém 5 MB nos demais. O controle de capacidade usa locks transacionais PostgreSQL independentes para pedidos e fotos; a verificação de idempotência precede a rejeição de novos pedidos por capacidade. Quando cheio, não exclui registros: informa indisponibilidade (503), preserva consultas e permite avaliações sem foto. Os tetos são operacionais, não medição de espaço efetivamente consumido. Monitorar tamanho do banco e ajustar após publicação; retenção automática de pedidos não implementada sem definição de política. Avaliações continuam moderadas, com aviso contra dados pessoais. Dois novos cenários PostgreSQL: preservação de registros no limite e rejeição de foto excessiva sem consumir avaliação. Teste com foto válida já existente. Validação pendente, assim como HTTPS, limites no proxy e navegação real.

## Validação da parte 4 e encerramento do desenvolvimento 8.2
[Execução 47230750659](https://github.com/LizReis/SiteCafeteriaAurora/actions/runs/47230750659): 321 testes aprovados, zero falhas, erros ou ignorados, BUILD SUCCESS. O desenvolvimento do perfil público está aprovado nos cenários testados. HTTPS, comportamento do proxy, consumo e navegação real permanecem para a validação do ambiente publicado. Não foi definida política de exclusão de pedidos.
