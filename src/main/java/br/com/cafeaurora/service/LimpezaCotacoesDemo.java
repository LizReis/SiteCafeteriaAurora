package br.com.cafeaurora.service;

import br.com.cafeaurora.repository.CotacaoPedidoRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("demo")
public class LimpezaCotacoesDemo {
    private final CotacaoPedidoRepository cotacoes;
    public LimpezaCotacoesDemo(CotacaoPedidoRepository cotacoes) { this.cotacoes = cotacoes; }

    // Margem de uma hora após expiração; não remove pedidos, nem seus históricos.
    @Scheduled(initialDelay = 600000, fixedDelay = 600000)
    public void limpar() {
        cotacoes.removerExpiradasAntesDe(Instant.now().minus(1, ChronoUnit.HOURS));
    }
}
