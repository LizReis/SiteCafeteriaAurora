package br.com.cafeaurora.model;

import br.com.cafeaurora.enums.StatusCobrancaPix;
import br.com.cafeaurora.pagamento.PixGateway;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"pedido_id", "tentativa"}))
public class CobrancaPix {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pedido_id")
    private Pedido pedido;
    @Column(unique = true, nullable = false, length = 43)
    private String referencia;
    @Column(nullable = false)
    private int tentativa;
    // H2 admite vários NULLs no índice único. Somente cobranças ativas preenchem esta coluna.
    @Column(unique = true)
    private Long pedidoAtivo;
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal valor;
    @Column(nullable = false, length = 3)
    private String moeda;
    @Column(nullable = false)
    private String gateway;
    @Column(unique = true)
    private String identificadorExterno;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private StatusCobrancaPix status;
    @Column(nullable = false)
    private Instant criadoEm;
    @Column(nullable = false)
    private Instant expiraEm;
    private Instant confirmadoEm;
    private Instant aprovarApos;

    protected CobrancaPix() {}

    public CobrancaPix(Pedido pedido, int tentativa, String gateway, PixGateway.Cobranca dados, Instant agora) {
        this.pedido = pedido;
        this.tentativa = tentativa;
        this.gateway = gateway;
        this.pedidoAtivo = pedido.getId();
        this.referencia = dados.referencia();
        this.identificadorExterno = dados.identificador();
        this.valor = dados.valor();
        this.moeda = dados.moeda();
        this.criadoEm = agora;
        this.expiraEm = dados.expiraEm();
        this.aprovarApos = dados.aprovarApos();
        this.status = StatusCobrancaPix.AGUARDANDO;
    }

    public void encerrar(StatusCobrancaPix novo, Instant agora) {
        if (status != StatusCobrancaPix.AGUARDANDO || novo == StatusCobrancaPix.AGUARDANDO)
            throw new IllegalStateException("Cobrança sem transição disponível");
        status = novo;
        pedidoAtivo = null;
        if (novo == StatusCobrancaPix.CONFIRMADA) confirmadoEm = agora;
    }

    public PixGateway.Cobranca dados() {
        return new PixGateway.Cobranca(referencia, identificadorExterno, valor, moeda, expiraEm, aprovarApos);
    }

    public Long getId() { return id; }
    public StatusCobrancaPix getStatus() { return status; }
    public int getTentativa() { return tentativa; }
    public Instant getCriadoEm() { return criadoEm; }
    public Instant getExpiraEm() { return expiraEm; }
    public Instant getConfirmadoEm() { return confirmadoEm; }
    public String getGateway() { return gateway; }
    public BigDecimal getValor() { return valor; }
    public String getMoeda() { return moeda; }
}
