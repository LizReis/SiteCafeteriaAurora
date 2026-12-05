package br.com.cafeaurora.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("demo & postgres")
@ConditionalOnProperty(name="cafe.demo.retencao.agendador", havingValue="true", matchIfMissing=true)
public class RetencaoPedidosAgendador {
    private static final Logger LOG=LoggerFactory.getLogger(RetencaoPedidosAgendador.class);
    private final RetencaoPedidosDemo retencao;
    private Instant proxima=Instant.EPOCH;

    public RetencaoPedidosAgendador(RetencaoPedidosDemo retencao) {
        this.retencao=retencao;
    }

    // Primeiro lote um minuto após iniciar (sem atrasar a prontidão HTTP).
    // Se houver mais candidatos, continua em lotes, dando oportunidade ao Pix.
    // Caso contrário, próxima manutenção em 24h; reinícios retomam do banco.
    @Scheduled(initialDelay=60000, fixedDelay=60000)
    public void verificar() {
        var agora=Instant.now();
        if (agora.isBefore(proxima)) return;
        try {
            var excedentes=retencao.limparExcedentesLote();
            var resultado=retencao.limparLote(agora);
            LOG.info("Retenção demonstrativa: {} pedidos vencidos, {} avaliações excedentes removidas, {} falhas",
                resultado.removidos(),excedentes.removidos(),resultado.falhas());
            if (!resultado.maisCandidatos() && !excedentes.maisCandidatos())
                proxima=Instant.now().plus(1,ChronoUnit.DAYS);
        } catch (RuntimeException ex) {
            LOG.warn("Manutenção demonstrativa indisponível; nova tentativa no próximo intervalo ({})",
                ex.getClass().getSimpleName());
        }
    }
}
