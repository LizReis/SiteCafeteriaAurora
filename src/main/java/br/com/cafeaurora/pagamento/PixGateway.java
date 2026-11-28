package br.com.cafeaurora.pagamento;

import br.com.cafeaurora.enums.StatusCobrancaPix;
import java.math.BigDecimal;
import java.time.Instant;

public interface PixGateway {
    record Cobranca(String referencia, String identificador, BigDecimal valor, String moeda,
                   Instant expiraEm, Instant aprovarApos) {}
    record Consulta(String referencia, String identificador, BigDecimal valor, String moeda,
                    StatusCobrancaPix status) {}

    String nome();
    Cobranca criar(String referencia, BigDecimal valor, Instant expiraEm, Instant aprovarApos);
    Consulta consultar(Cobranca cobranca, Instant agora);
}
