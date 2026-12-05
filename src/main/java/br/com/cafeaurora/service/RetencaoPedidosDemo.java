package br.com.cafeaurora.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Retenção temporal exclusiva do banco demonstrativo. */
@Service
@Profile("demo & postgres")
public class RetencaoPedidosDemo {
    private static final Logger LOG = LoggerFactory.getLogger(RetencaoPedidosDemo.class);
    private static final int LOTE = 25;
    public static final int MAX_AVALIACOES_APROVADAS = 10;
    private static final String ELEGIVEL = """
        ((a.id is null and greatest(p.criado_em,
            (select max(h.alterado_em) from historico_status_pedido h where h.pedido_id=p.id),
            (select max(e.ocorrido_em) from evento_financeiro e where e.pedido_id=p.id),
            (select max(c.criado_em) from cobranca_pix c where c.pedido_id=p.id),
            (select max(c.confirmado_em) from cobranca_pix c where c.pedido_id=p.id)) <= ?)
         or (a.status_moderacao='PENDENTE' and a.criada_em <= ?)
         or (a.status_moderacao='REJEITADA' and a.moderada_em <= ?))
        """;
    private final JdbcTemplate jdbc;
    private final ExclusaoPedidoDemo exclusao;
    private final TransactionTemplate transacao;

    public RetencaoPedidosDemo(JdbcTemplate jdbc, ExclusaoPedidoDemo exclusao, PlatformTransactionManager manager) {
        this.jdbc=jdbc;
        this.exclusao=exclusao;
        this.transacao=new TransactionTemplate(manager);
        this.transacao.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.transacao.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.transacao.setTimeout(20);
    }

    public record Resultado(int removidos, int falhas, boolean maisCandidatos) {}

    /**
     * Um lote pequeno por chamada. A listagem inicial não autoriza excluir:
     * a elegibilidade é verificada novamente após obter os locks.
     */
    public Resultado limparLote(Instant agora) {
        var limite=Timestamp.from(agora.minus(7,ChronoUnit.DAYS));
        var candidatos=jdbc.queryForList("""
            select p.id from pedidos p left join avaliacoes a on a.pedido_id=p.id
            where
            """ + ELEGIVEL + " order by p.id limit ?",Long.class,limite,limite,limite,LOTE+1);
        int removidos=0, falhas=0;
        for (Long id : candidatos.stream().limit(LOTE).toList()) {
            try {
                if (Boolean.TRUE.equals(transacao.execute(tx -> {
                    bloquearRetencao();
                    if (!bloquearPedido(id)) return false;
                    // Nova instrução SQL em READ COMMITTED, depois do lock.
                    // Status, pagamento, registro de avaliação e moderação concorrentes
                    // não podem tornar um pedido elegível entre este ponto e a exclusão.
                    var aindaElegivel=jdbc.queryForObject("""
                        select count(*) from pedidos p left join avaliacoes a on a.pedido_id=p.id
                        where p.id=? and
                        """ + ELEGIVEL,Long.class,id,limite,limite,limite);
                    return Long.valueOf(1).equals(aindaElegivel) && exclusao.excluir(id);
                }))) removidos++;
            } catch (RuntimeException ex) {
                falhas++;
                LOG.warn("Falha ao excluir registro demonstrativo; transação revertida ({})",
                    ex.getClass().getSimpleName());
            }
        }
        return new Resultado(removidos,falhas,candidatos.size()>LOTE);
    }

    /**
     * Moderação e manutenção compartilham lock transacional global, seguido do
     * lock do pedido. A etapa de ranking reutilizará a mesma ordem.
     */
    @Transactional(propagation=Propagation.MANDATORY)
    public void bloquearModeracao(Long avaliacaoId) {
        bloquearRetencao();
        var ids=jdbc.queryForList("select pedido_id from avaliacoes where id=?",Long.class,avaliacaoId);
        if (ids.isEmpty() || !bloquearPedido(ids.getFirst()))
            throw new br.com.cafeaurora.exception.RecursoNaoEncontradoException("Recurso não encontrado");
    }

    /**
     * A aprovação já deve estar sincronizada com o banco (flush JPA).
     * O ranking e as exclusões fazem parte da mesma transação da moderação.
     */
    @Transactional(propagation=Propagation.MANDATORY)
    public int limitarAprovadas() {
        bloquearRetencao();
        return removerExcedentes(Integer.MAX_VALUE).removidos();
    }

    /** Recuperação de excedentes legados em lotes pequenos na manutenção. */
    public Resultado limparExcedentesLote() {
        return transacao.execute(tx -> {
            bloquearRetencao();
            return removerExcedentes(LOTE);
        });
    }

    private Resultado removerExcedentes(int maximo) {
        // Sob o mesmo lock global das aprovações, a posição no ranking é estável.
        // Pendentes e rejeitadas jamais participam desta seleção.
        var ids=jdbc.queryForList("""
            select pedido_id from avaliacoes
            where status_moderacao='APROVADA'
            order by criada_em desc, id desc
            offset ? limit ?
            """,Long.class,MAX_AVALIACOES_APROVADAS,
                maximo==Integer.MAX_VALUE ? maximo : maximo+1);
        int removidos=0;
        for (Long id : ids.stream().limit(maximo).toList()) {
            if (!exclusao.excluir(id))
                throw new IllegalStateException("Pedido de avaliação excedente não encontrado");
            removidos++;
        }
        return new Resultado(removidos,0,ids.size()>maximo);
    }

    private void bloquearRetencao() {
        jdbc.execute((ConnectionCallback<Void>) con -> {
            try (var stmt=con.prepareStatement("select pg_advisory_xact_lock(817204, 3)")) {
                stmt.execute();
            }
            return null;
        });
    }

    private boolean bloquearPedido(Long id) {
        return !jdbc.queryForList("select id from pedidos where id=? for update",Long.class,id).isEmpty();
    }
}
