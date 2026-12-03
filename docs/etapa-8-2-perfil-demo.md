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
