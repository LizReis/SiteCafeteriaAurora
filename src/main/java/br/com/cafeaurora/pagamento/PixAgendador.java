package br.com.cafeaurora.pagamento;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "cafe.pix.agendador", havingValue = "true", matchIfMissing = true)
public class PixAgendador {
    private static final Logger LOG = LoggerFactory.getLogger(PixAgendador.class);
    private final PagamentoService pagamentos;

    public PixAgendador(PagamentoService pagamentos) {
        this.pagamentos = pagamentos;
    }

    @Scheduled(fixedDelayString = "${cafe.pix.verificacao-ms:1000}")
    void verificar() {
        for (Long id : pagamentos.buscarVencidas()) {
            try {
                pagamentos.reconciliar(id);
            } catch (RuntimeException ex) {
                LOG.warn("Falha na reconciliação de uma cobrança Pix, será reavaliada ({})",
                    ex.getClass().getSimpleName());
            }
        }
    }
}
