package br.com.cafeaurora.service;

import br.com.cafeaurora.exception.CapacidadeDemoException;
import br.com.cafeaurora.exception.EntradaInvalidaException;
import br.com.cafeaurora.repository.AvaliacaoFotoRepository;
import br.com.cafeaurora.repository.PedidoRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@Profile("demo")
public class CapacidadeDemo {
    public static final long MAX_FOTO_BYTES = 1024L * 1024;
    private final JdbcTemplate jdbc;
    private final PedidoRepository pedidos;
    private final AvaliacaoFotoRepository fotos;
    private final long maxPedidos, maxFotos;

    public CapacidadeDemo(JdbcTemplate jdbc, PedidoRepository pedidos, AvaliacaoFotoRepository fotos,
                          @Value("${cafe.demo.max-pedidos:2000}") long maxPedidos,
                          @Value("${cafe.demo.max-fotos:100}") long maxFotos) {
        if (maxPedidos < 1 || maxFotos < 1) throw new IllegalArgumentException("Limites demo inválidos");
        this.jdbc = jdbc; this.pedidos = pedidos; this.fotos = fotos;
        this.maxPedidos = maxPedidos; this.maxFotos = maxFotos;
    }

    // O lock transacional PostgreSQL impede que checkouts concorrentes ultrapassem
    // a cota. A transação mantém o lock até o commit ou rollback do novo registro.
    public void bloquearCriacaoPedido() { bloquear(1); }
    public void verificarNovoPedido() {
        if (pedidos.count() >= maxPedidos)
            throw new CapacidadeDemoException("A demonstração atingiu a capacidade de pedidos. Consulte seus pedidos existentes.");
    }
    public void verificarFoto(long bytes) {
        if (bytes > MAX_FOTO_BYTES)
            throw new EntradaInvalidaException("Na demonstração, a foto deve ter no máximo 1 MB. Reduza o tamanho ou envie sem foto.");
    }
    public void reservarFoto() {
        bloquear(2);
        if (fotos.count() >= maxFotos)
            throw new CapacidadeDemoException("A demonstração atingiu o limite de fotos. Envie sua avaliação sem foto.");
    }
    private void bloquear(int categoria) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("O limite demonstrativo exige transação ativa");
        jdbc.execute((ConnectionCallback<Void>) con -> {
            try (var stmt = con.prepareStatement("select pg_advisory_xact_lock(817204, ?)")) {
                stmt.setInt(1, categoria);
                stmt.execute();
            }
            return null;
        });
    }
}
