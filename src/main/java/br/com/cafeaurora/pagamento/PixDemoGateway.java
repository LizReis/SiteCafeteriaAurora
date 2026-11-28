package br.com.cafeaurora.pagamento;

import br.com.cafeaurora.enums.StatusCobrancaPix;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class PixDemoGateway implements PixGateway {
    public String nome() { return "DEMONSTRACAO"; }

    public Cobranca criar(String referencia, BigDecimal valor, Instant expiraEm, Instant aprovarApos) {
        return new Cobranca(referencia, "demo-" + referencia, valor, "BRL", expiraEm, aprovarApos);
    }

    public Consulta consultar(Cobranca cobranca, Instant agora) {
        var status = StatusCobrancaPix.AGUARDANDO;
        if (!agora.isBefore(cobranca.expiraEm())) status = StatusCobrancaPix.EXPIRADA;
        else if (cobranca.aprovarApos() != null && !agora.isBefore(cobranca.aprovarApos()))
            status = StatusCobrancaPix.CONFIRMADA;
        return new Consulta(cobranca.referencia(), cobranca.identificador(), cobranca.valor(), cobranca.moeda(), status);
    }
}
