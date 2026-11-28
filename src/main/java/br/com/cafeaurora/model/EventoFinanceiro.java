package br.com.cafeaurora.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
public class EventoFinanceiro {
    public enum Tipo {
        CRIACAO_PIX, CONFIRMACAO_PIX, EXPIRACAO_PIX, CANCELAMENTO_PIX, FALHA_PIX,
        RECEBIMENTO_PRESENCIAL, CANCELAMENTO_PAGAMENTO, DEVOLUCAO_PENDENTE
    }
    public enum Origem { CHECKOUT, CLIENTE, AGENDADOR, ADMINISTRACAO }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Pedido pedido;
    @ManyToOne(fetch = FetchType.LAZY)
    private CobrancaPix cobranca;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Tipo tipo;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Origem origem;
    private String anterior;
    private String novo;
    @Column(nullable = false)
    private Instant ocorridoEm;
    private String responsavel;
    @Column(nullable = false, unique = true)
    private String chaveEvento;

    protected EventoFinanceiro() {}

    public EventoFinanceiro(Pedido pedido, CobrancaPix cobranca, Tipo tipo, Origem origem,
                            String anterior, String novo, Instant ocorridoEm, String responsavel) {
        this.pedido = pedido;
        this.cobranca = cobranca;
        this.tipo = tipo;
        this.origem = origem;
        this.anterior = anterior;
        this.novo = novo;
        this.ocorridoEm = ocorridoEm;
        this.responsavel = responsavel;
        this.chaveEvento = pedido.getId() + ":" + tipo + ":" + (cobranca == null ? "-" : cobranca.getTentativa());
    }

    public Tipo getTipo() { return tipo; }
    public Origem getOrigem() { return origem; }
    public String getEstadoAnterior() { return anterior; }
    public String getEstadoNovo() { return novo; }
    public Instant getOcorridoEm() { return ocorridoEm; }
    public String getResponsavel() { return responsavel; }
}
