package br.com.cafeaurora.service;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Primitiva de exclusão física para a política de retenção demonstrativa.
 * Não possui endpoint, agendamento ou seleção automática de registros.
 * O chamador deve selecionar e revalidar a elegibilidade sob lock, na mesma
 * transação, antes de invocar este serviço. Não usar para dados reais.
 */
@Service
@Profile("demo & postgres")
public class ExclusaoPedidoDemo {
    private final JdbcTemplate jdbc;

    public ExclusaoPedidoDemo(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean excluir(Long pedidoId) {
        if (pedidoId == null || pedidoId <= 0)
            throw new IllegalArgumentException("Identificador de pedido inválido");

        // Mesmo lock de linha utilizado nas alterações de status, Pix e registro de avaliação.
        if (jdbc.queryForList("select id from pedidos where id = ? for update",
                Long.class, pedidoId).isEmpty()) return false;

        // @Lob em PostgreSQL usa Large Object. A exclusão da linha não libera
        // o objeto automaticamente. Recusar referências compartilhadas inesperadas.
        var compartilhadas = jdbc.queryForObject("""
            select count(*) from avaliacoes_fotos f
            join avaliacoes a on a.id = f.avaliacao_id
            join avaliacoes_fotos outra on outra.conteudo = f.conteudo and outra.id <> f.id
            where a.pedido_id = ?
            """, Long.class, pedidoId);
        if (compartilhadas != null && compartilhadas > 0)
            throw new IllegalStateException("Fotografia compartilhada: exclusão interrompida");

        var removidos = jdbc.queryForList("""
            select lo_unlink(f.conteudo)
            from avaliacoes_fotos f join avaliacoes a on a.id = f.avaliacao_id
            where a.pedido_id = ?
            """, Integer.class, pedidoId);
        if (removidos.stream().anyMatch(resultado -> resultado == null || resultado != 1))
            throw new IllegalStateException("Falha ao liberar fotografia do pedido");

        jdbc.update("""
            delete from avaliacoes_fotos where avaliacao_id in
                (select id from avaliacoes where pedido_id = ?)
            """, pedidoId);
        jdbc.update("delete from avaliacoes where pedido_id = ?", pedidoId);
        // Eventos referenciam cobranças Pix, portanto devem ser excluídos antes delas.
        jdbc.update("delete from evento_financeiro where pedido_id = ?", pedidoId);
        jdbc.update("delete from cobranca_pix where pedido_id = ?", pedidoId);
        jdbc.update("delete from historico_status_pedido where pedido_id = ?", pedidoId);
        jdbc.update("delete from itens_pedido where pedido_id = ?", pedidoId);
        if (jdbc.update("delete from pedidos where id = ?", pedidoId) != 1)
            throw new IllegalStateException("Pedido não removido integralmente");
        return true;
    }
}
