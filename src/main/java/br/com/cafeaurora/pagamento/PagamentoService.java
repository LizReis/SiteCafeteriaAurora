package br.com.cafeaurora.pagamento;

import br.com.cafeaurora.enums.*;
import br.com.cafeaurora.exception.*;
import br.com.cafeaurora.model.*;
import br.com.cafeaurora.repository.*;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static br.com.cafeaurora.enums.StatusCobrancaPix.*;
import static br.com.cafeaurora.model.EventoFinanceiro.Tipo.*;

@Service
public class PagamentoService {
    private final PedidoRepository pedidos;
    private final CobrancaPixRepository cobrancas;
    private final EventoFinanceiroRepository eventos;
    private final PixGateway gateway;
    private final PixConfig.Opcoes opcoes;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public PagamentoService(PedidoRepository pedidos, CobrancaPixRepository cobrancas,
                            EventoFinanceiroRepository eventos, PixGateway gateway,
                            PixConfig.Opcoes opcoes, Clock clock) {
        this.pedidos = pedidos;
        this.cobrancas = cobrancas;
        this.eventos = eventos;
        this.gateway = gateway;
        this.opcoes = opcoes;
        this.clock = clock;
    }

    public record PixPublico(StatusCobrancaPix status, Instant expiraEm, Instant novaTentativaApos,
                             String codigoDemonstrativo) {}
    public record Detalhe(boolean legado, boolean confirmarPresencial, boolean devolucaoPendente,
                          BigDecimal trocoPara, BigDecimal troco, List<CobrancaPix> cobrancas,
                          List<EventoFinanceiro> eventos) {}

    public boolean pixDisponivel() { return opcoes.demonstracao(); }

    @Transactional
    public void iniciar(Pedido pedido) {
        if (pedido.getFormaPagamento() != FormaPagamento.PIX) return;
        if (!pixDisponivel()) throw new EntradaInvalidaException("Pix indisponível");
        criar(pedido, 1, agora(), EventoFinanceiro.Origem.CHECKOUT);
    }

    @Transactional
    public void tentarNovamente(String referencia) {
        if (referencia == null || !referencia.matches("[A-Za-z0-9_-]{43}"))
            throw new RecursoNaoEncontradoException("Pedido não encontrado");
        Pedido pedido = pedidos.buscarPorReferenciaComLock(referencia).orElseThrow(
            () -> new RecursoNaoEncontradoException("Pedido não encontrado"));
        var ultima = ultima(pedido);
        Instant agora = agora();
        Instant elegivel = novaTentativaApos(pedido, ultima);
        if (elegivel == null || agora.isBefore(elegivel))
            throw new RegraNegocioException("Nova cobrança Pix indisponível neste momento");
        criar(pedido, ultima.getTentativa() + 1, agora, EventoFinanceiro.Origem.CLIENTE);
    }

    private Instant novaTentativaApos(Pedido pedido, CobrancaPix ultima) {
        if (!pixDisponivel() || !pixPendente(pedido) || ultima == null
            || ultima.getTentativa() >= opcoes.maxTentativas()
            || (ultima.getStatus() != EXPIRADA && ultima.getStatus() != FALHA)) return null;
        return ultima.getCriadoEm().plus(opcoes.intervalo());
    }

    private boolean pixPendente(Pedido pedido) {
        return pedido.getFormaPagamento() == FormaPagamento.PIX && pedido.isPagamentoPendente();
    }

    private CobrancaPix ultima(Pedido pedido) {
        return cobrancas.findFirstByPedidoIdOrderByTentativaDesc(pedido.getId()).orElse(null);
    }

    private void criar(Pedido pedido, int tentativa, Instant agora, EventoFinanceiro.Origem origem) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String referencia = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var dados = gateway.criar(referencia, pedido.getTotal(), agora.plus(opcoes.expiracao()),
            opcoes.aprovacaoAutomatica() ? agora.plus(opcoes.atraso()) : null);
        if (!referencia.equals(dados.referencia()) || !"BRL".equals(dados.moeda())
            || pedido.getTotal().compareTo(dados.valor()) != 0 || !dados.expiraEm().isAfter(agora))
            throw new RegraNegocioException("Dados da cobrança Pix inválidos");
        var cobranca = cobrancas.save(new CobrancaPix(pedido, tentativa, gateway.nome(), dados, agora));
        registrar(pedido, cobranca, CRIACAO_PIX, origem, null, AGUARDANDO, agora, null);
    }

    @Transactional(readOnly = true)
    public PixPublico consultarPix(Pedido pedido) {
        if (pedido.getFormaPagamento() != FormaPagamento.PIX) return null;
        var ultima = ultima(pedido);
        if (ultima == null) return null;
        String codigo = ultima.getStatus() == AGUARDANDO ? "DEMONSTRACAO-SEM-VALOR-" + ultima.getTentativa() : null;
        return new PixPublico(ultima.getStatus(), ultima.getExpiraEm(), novaTentativaApos(pedido, ultima), codigo);
    }

    @Transactional(readOnly = true)
    public Detalhe detalhar(Long id) {
        Pedido pedido = pedidos.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Pedido não encontrado"));
        var historico = eventos.findByPedidoIdOrderByOcorridoEmAscIdAsc(id);
        return new Detalhe(!pedido.isControleFinanceiro(), presencialPendente(pedido),
            historico.stream().anyMatch(e -> e.getTipo() == DEVOLUCAO_PENDENTE), pedido.getTrocoPara(),
            pedido.getTroco(), cobrancas.findByPedidoIdOrderByTentativaDesc(id), historico);
    }

    private boolean presencialPendente(Pedido pedido) {
        return pedido.getFormaPagamento() != FormaPagamento.PIX && pedido.isPagamentoPendente();
    }

    @Transactional
    public void confirmarPresencial(Long id, String responsavel) {
        var pedido = pedidos.buscarParaAtualizarStatus(id).orElseThrow(
            () -> new RecursoNaoEncontradoException("Pedido não encontrado"));
        if (!presencialPendente(pedido)) throw new RegraNegocioException("Recebimento presencial indisponível");
        pedido.confirmarPagamento();
        registrar(pedido, null, RECEBIMENTO_PRESENCIAL, EventoFinanceiro.Origem.ADMINISTRACAO,
            StatusPagamento.PENDENTE, StatusPagamento.CONFIRMADO, agora(), responsavel);
    }

    @Transactional
    public void cancelar(Pedido pedido, String responsavel) {
        Instant agora = agora();
        var cobranca = pedido.getFormaPagamento() == FormaPagamento.PIX ? ultima(pedido) : null;
        if (cobranca != null && cobranca.getStatus() == AGUARDANDO) {
            cobranca.encerrar(CANCELADA, agora);
            registrar(pedido, cobranca, CANCELAMENTO_PIX, EventoFinanceiro.Origem.ADMINISTRACAO,
                AGUARDANDO, CANCELADA, agora, responsavel);
        } else if (pedido.getStatusPagamento() == StatusPagamento.PENDENTE) {
            registrar(pedido, cobranca, CANCELAMENTO_PAGAMENTO, EventoFinanceiro.Origem.ADMINISTRACAO,
                StatusPagamento.PENDENTE, StatusPagamento.PENDENTE, agora, responsavel);
        }
        if (pedido.getStatusPagamento() == StatusPagamento.CONFIRMADO) {
            registrar(pedido, cobranca, DEVOLUCAO_PENDENTE, EventoFinanceiro.Origem.ADMINISTRACAO,
                StatusPagamento.CONFIRMADO, StatusPagamento.CONFIRMADO, agora, responsavel);
        }
    }

    public List<Long> buscarVencidas() {
        return pixDisponivel() ? cobrancas.buscarVencidas(clock.instant(), opcoes.aprovacaoAutomatica(), PageRequest.of(0, 100))
            : List.of();
    }

    @Transactional
    public void reconciliar(Long id) {
        if (!pixDisponivel()) return;
        var pedido = pedidos.buscarParaAtualizarStatus(id).orElse(null);
        if (pedido == null || !pixPendente(pedido)) return;
        var cobranca = ultima(pedido);
        if (cobranca == null || cobranca.getStatus() != AGUARDANDO) return;
        Instant agora = agora();
        var dados = cobranca.dados();
        StatusCobrancaPix novo;
        if (!agora.isBefore(dados.expiraEm())) novo = EXPIRADA;
        else {
            if (!opcoes.aprovacaoAutomatica() || dados.aprovarApos() == null || agora.isBefore(dados.aprovarApos())) return;
            var resultado = gateway.consultar(dados, agora);
            novo = gateway.nome().equals(cobranca.getGateway()) && dados.referencia().equals(resultado.referencia())
                && Objects.equals(dados.identificador(), resultado.identificador()) && "BRL".equals(resultado.moeda())
                && resultado.status() != null && resultado.valor() != null && dados.valor().compareTo(resultado.valor()) == 0
                && pedido.getTotal().compareTo(resultado.valor()) == 0 ? resultado.status() : FALHA;
        }
        if (novo == AGUARDANDO) return;
        if (novo == CONFIRMADA) pedido.confirmarPagamento();
        cobranca.encerrar(novo, agora);
        var evento = switch (novo) {
            case CONFIRMADA -> CONFIRMACAO_PIX;
            case EXPIRADA -> EXPIRACAO_PIX;
            case CANCELADA -> CANCELAMENTO_PIX;
            default -> FALHA_PIX;
        };
        registrar(pedido, cobranca, evento, EventoFinanceiro.Origem.AGENDADOR, AGUARDANDO, novo, agora, null);
    }

    private Instant agora() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }

    private void registrar(Pedido pedido, CobrancaPix cobranca, EventoFinanceiro.Tipo tipo,
                           EventoFinanceiro.Origem origem, Enum<?> anterior, Enum<?> novo,
                           Instant agora, String responsavel) {
        eventos.save(new EventoFinanceiro(pedido, cobranca, tipo, origem,
            anterior == null ? null : anterior.name(), novo.name(), agora, responsavel));
    }
}
