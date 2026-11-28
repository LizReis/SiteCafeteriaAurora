package br.com.cafeaurora;

import br.com.cafeaurora.dto.*;
import br.com.cafeaurora.enums.*;
import br.com.cafeaurora.exception.*;
import br.com.cafeaurora.model.*;
import br.com.cafeaurora.pagamento.*;
import br.com.cafeaurora.repository.*;
import br.com.cafeaurora.service.*;
import jakarta.servlet.Filter;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static br.com.cafeaurora.enums.StatusCobrancaPix.*;
import static br.com.cafeaurora.enums.StatusPagamento.*;
import static br.com.cafeaurora.enums.StatusPedido.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:pagamentos;DB_CLOSE_DELAY=-1",
    "cafe.pix.modo=DEMONSTRACAO", "cafe.pix.agendador=false"
})
@ActiveProfiles("test")
class PagamentoIntegracaoTests {
    private static final Instant INICIO = Instant.parse("2026-01-01T12:00:00Z");

    @Autowired PedidoService checkout;
    @Autowired PagamentoService pagamentos;
    @Autowired AdminPedidoService admin;
    @Autowired CategoriaRepository categorias;
    @Autowired ProdutoRepository produtos;
    @Autowired CobrancaPixRepository cobrancas;
    @Autowired PedidoRepository pedidos;
    @Autowired WebApplicationContext context;
    @Autowired Filter springSecurityFilterChain;
    @MockitoBean Clock clock;
    @MockitoSpyBean PixDemoGateway gateway;
    @MockitoSpyBean EventoFinanceiroRepository eventos;
    Produto produto;

    @BeforeEach void preparar() {
        tempo(0);
        var categoria = categorias.save(new Categoria(UUID.randomUUID().toString(), null, true, TipoCardapio.CAFE, 0));
        produto = produtos.save(new Produto("Café", null, new BigDecimal("10.00"), null, categoria, true, true));
    }

    private void tempo(long segundos) { when(clock.instant()).thenReturn(INICIO.plusSeconds(segundos)); }

    private PedidoRequest requisicao(FormaPagamento forma, TipoAtendimento tipo, BigDecimal troco) {
        var itens = List.of(new ItemPedidoRequest(produto.getId(), 1));
        var cotacao = checkout.cotar(new CotacaoRequest(tipo, itens));
        var endereco = tipo == TipoAtendimento.ENTREGA
            ? new EnderecoRequest("01310000", "Rua Teste", "1", null, "Centro") : null;
        return new PedidoRequest("Cliente", "11999999999", "teste@example.com", tipo, forma,
            endereco, null, itens, cotacao.cotacao(), troco);
    }

    private PedidoResponse pedido(FormaPagamento forma, TipoAtendimento tipo, BigDecimal troco) {
        return checkout.criar(requisicao(forma, tipo, troco), UUID.randomUUID().toString());
    }

    private CobrancaPix cobranca(PedidoResponse p) {
        return cobrancas.findFirstByPedidoIdOrderByTentativaDesc(p.id()).orElseThrow();
    }

    @Test void criaPixPeloTotalPersistidoEReutilizaCheckout() {
        var req = requisicao(FormaPagamento.PIX, TipoAtendimento.ENTREGA, null);
        String chave = UUID.randomUUID().toString();
        var p = checkout.criar(req, chave);
        assertEquals(p, checkout.criar(req, chave));
        var c = cobranca(p);
        assertEquals(new BigDecimal("17.00"), c.getValor());
        assertEquals("BRL", c.getMoeda());
        assertTrue(c.dados().referencia().matches("[A-Za-z0-9_-]{43}"));
        assertNotEquals(p.referencia(), c.dados().referencia());
        assertEquals(AGUARDANDO, p.pix().status());
        assertEquals(1, pagamentos.detalhar(p.id()).eventos().size());
        assertThrows(RegraNegocioException.class, () -> admin.atualizarStatus(p.id(), EM_PREPARO));
        assertThrows(RegraNegocioException.class, () -> pagamentos.confirmarPresencial(p.id(), "admin"));
        tempo(19);
        pagamentos.reconciliar(p.id());
        assertEquals(PENDENTE, checkout.consultar(p.referencia()).statusPagamento());
        tempo(20);
        assertTrue(pagamentos.buscarVencidas().contains(p.id()));
        pagamentos.reconciliar(p.id());
        pagamentos.reconciliar(p.id());
        var confirmado = checkout.consultar(p.referencia());
        assertEquals(RECEBIDO, confirmado.status());
        assertEquals(CONFIRMADO, confirmado.statusPagamento());
        assertEquals(CONFIRMADA, confirmado.pix().status());
        assertEquals(INICIO.plusSeconds(20), cobranca(p).getConfirmadoEm());
        assertEquals(2, pagamentos.detalhar(p.id()).eventos().size());
        admin.atualizarStatus(p.id(), EM_PREPARO);
    }

    @Test void expiraNoLimiteEPermiteApenasUmaNovaTentativaConcorrente() throws Exception {
        var p = pedido(FormaPagamento.PIX, TipoAtendimento.RETIRADA, null);
        tempo(300);
        pagamentos.reconciliar(p.id());
        assertEquals(EXPIRADA, cobranca(p).getStatus());
        assertEquals(PENDENTE, checkout.consultar(p.referencia()).statusPagamento());
        concorrer(() -> pagamentos.tentarNovamente(p.referencia()), () -> pagamentos.tentarNovamente(p.referencia()));
        assertEquals(2, cobranca(p).getTentativa());
        assertEquals(3, pagamentos.detalhar(p.id()).eventos().size());
        tempo(600);
        pagamentos.reconciliar(p.id());
        pagamentos.tentarNovamente(p.referencia());
        tempo(900);
        pagamentos.reconciliar(p.id());
        assertThrows(RegraNegocioException.class, () -> pagamentos.tentarNovamente(p.referencia()));
    }

    @Test void falhaComDivergenciaDeValorOuDeCobrancaEAplicaIntervalo() {
        var p = pedido(FormaPagamento.PIX, TipoAtendimento.RETIRADA, null);
        var outro = pedido(FormaPagamento.PIX, TipoAtendimento.RETIRADA, null);
        var dados = cobranca(outro).dados();
        doReturn(new PixGateway.Consulta(dados.referencia(), dados.identificador(), dados.valor(), "BRL", CONFIRMADA))
            .when(gateway).consultar(any(), any());
        tempo(20);
        pagamentos.reconciliar(p.id());
        assertEquals(FALHA, cobranca(p).getStatus());
        assertEquals(AGUARDANDO, cobranca(outro).getStatus());
        assertThrows(RegraNegocioException.class, () -> pagamentos.tentarNovamente(p.referencia()));
        tempo(30);
        pagamentos.tentarNovamente(p.referencia());
        var atual = cobranca(p).dados();
        doReturn(new PixGateway.Consulta(atual.referencia(), atual.identificador(), BigDecimal.ONE, "BRL", CONFIRMADA))
            .when(gateway).consultar(any(), any());
        tempo(50);
        pagamentos.reconciliar(p.id());
        assertEquals(FALHA, cobranca(p).getStatus());
        assertEquals(PENDENTE, checkout.consultar(p.referencia()).statusPagamento());
    }

    @ParameterizedTest @EnumSource(value = FormaPagamento.class, names = "PIX", mode = EnumSource.Mode.EXCLUDE)
    void permiteAndamentoPresencialMasExigePagamentoParaConcluir(FormaPagamento forma) throws Exception {
        for (var tipo : TipoAtendimento.values()) {
            var p = pedido(forma, tipo, null);
            admin.atualizarStatus(p.id(), EM_PREPARO);
            admin.atualizarStatus(p.id(), PRONTO);
            if (tipo == TipoAtendimento.ENTREGA) admin.atualizarStatus(p.id(), EM_ENTREGA);
            assertThrows(RegraNegocioException.class, () -> admin.atualizarStatus(p.id(), CONCLUIDO));
            concorrer(() -> pagamentos.confirmarPresencial(p.id(), "um"), () -> pagamentos.confirmarPresencial(p.id(), "dois"));
            assertEquals(1, pagamentos.detalhar(p.id()).eventos().size());
            assertEquals(tipo == TipoAtendimento.ENTREGA ? EM_ENTREGA : PRONTO, checkout.consultar(p.referencia()).status());
            admin.atualizarStatus(p.id(), CONCLUIDO);
        }
    }

    @Test void cancelaSemRecebimentoTardioERegistraDevolucaoQuandoHouveConfirmacao() throws Exception {
        var pendente = pedido(FormaPagamento.PIX, TipoAtendimento.RETIRADA, null);
        admin.atualizarStatus(pendente.id(), CANCELADO);
        tempo(20);
        pagamentos.reconciliar(pendente.id());
        assertEquals(CANCELADA, cobranca(pendente).getStatus());
        assertEquals(PENDENTE, checkout.consultar(pendente.referencia()).statusPagamento());
        assertThrows(RegraNegocioException.class, () -> pagamentos.tentarNovamente(pendente.referencia()));

        var corrida = pedido(FormaPagamento.PIX, TipoAtendimento.RETIRADA, null);
        tempo(40);
        concorrer(() -> pagamentos.reconciliar(corrida.id()), () -> admin.atualizarStatus(corrida.id(), CANCELADO));
        var finalizado = checkout.consultar(corrida.referencia());
        assertEquals(CANCELADO, finalizado.status());
        assertEquals(finalizado.statusPagamento() == CONFIRMADO, pagamentos.detalhar(corrida.id()).devolucaoPendente());
        assertEquals(finalizado.statusPagamento() == CONFIRMADO ? CONFIRMADA : CANCELADA, finalizado.pix().status());

        var cartao = pedido(FormaPagamento.CARTAO_DEBITO, TipoAtendimento.RETIRADA, null);
        admin.atualizarStatus(cartao.id(), CANCELADO);
        assertThrows(RegraNegocioException.class, () -> pagamentos.confirmarPresencial(cartao.id(), "admin"));
        assertEquals(EventoFinanceiro.Tipo.CANCELAMENTO_PAGAMENTO,
            pagamentos.detalhar(cartao.id()).eventos().getFirst().getTipo());

        var dinheiro = pedido(FormaPagamento.DINHEIRO, TipoAtendimento.RETIRADA, null);
        pagamentos.confirmarPresencial(dinheiro.id(), "admin");
        admin.atualizarStatus(dinheiro.id(), CANCELADO);
        assertTrue(pagamentos.detalhar(dinheiro.id()).devolucaoPendente());
        assertEquals(CONFIRMADO, checkout.consultar(dinheiro.referencia()).statusPagamento());
    }

    @Test void rollbackSeHistoricoFalharNoCheckoutOuNaConfirmacao() {
        var req = requisicao(FormaPagamento.PIX, TipoAtendimento.RETIRADA, null);
        String chave = UUID.randomUUID().toString();
        long contagem = pedidos.count();
        doThrow(new IllegalStateException("falha de gravação")).when(eventos).save(any());
        assertThrows(IllegalStateException.class, () -> checkout.criar(req, chave));
        assertEquals(contagem, pedidos.count());
        reset(eventos);
        var p = checkout.criar(req, chave);
        tempo(20);
        doThrow(new IllegalStateException("falha de gravação")).when(eventos).save(any());
        assertThrows(IllegalStateException.class, () -> pagamentos.reconciliar(p.id()));
        assertEquals(PENDENTE, checkout.consultar(p.referencia()).statusPagamento());
        assertEquals(AGUARDANDO, cobranca(p).getStatus());
        reset(eventos);
        pagamentos.reconciliar(p.id());
        assertEquals(CONFIRMADO, checkout.consultar(p.referencia()).statusPagamento());
    }

    @Test void validaTrocoSemMudarTotal() {
        var p = pedido(FormaPagamento.DINHEIRO, TipoAtendimento.RETIRADA, new BigDecimal("20.00"));
        assertEquals(new BigDecimal("10.00"), p.total());
        assertEquals(new BigDecimal("10.00"), p.troco());
        for (String invalido : List.of("-1", "9.99", "10.001", "100000000")) {
            assertThrows(EntradaInvalidaException.class,
                () -> pedido(FormaPagamento.DINHEIRO, TipoAtendimento.RETIRADA, new BigDecimal(invalido)));
        }
        assertThrows(EntradaInvalidaException.class,
            () -> pedido(FormaPagamento.CARTAO_CREDITO, TipoAtendimento.RETIRADA, new BigDecimal("20")));
    }

    @Test void protegeRotasEPublicaSomenteDadosNecessarios() throws Exception {
        var p = pedido(FormaPagamento.PIX, TipoAtendimento.RETIRADA, null);
        var mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(springSecurityFilterChain).build();
        String consulta = "/api/pedidos/consulta/" + p.referencia();
        mvc.perform(get(consulta)).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.pix.referencia").doesNotExist()).andExpect(jsonPath("$.pix.identificador").doesNotExist())
            .andExpect(jsonPath("$.historicoFinanceiro").doesNotExist()).andExpect(jsonPath("$.responsavel").doesNotExist());
        mvc.perform(post(consulta + "/pix")).andExpect(status().isForbidden());
        mvc.perform(get("/api/pedidos/consulta/" + p.id())).andExpect(status().isNotFound());
        var pagina = mvc.perform(get("/pedido-confirmado")).andReturn().getRequest();
        var csrf = (CsrfToken) pagina.getAttribute(CsrfToken.class.getName());
        String token = csrf.getToken();
        var sessao = (MockHttpSession) pagina.getSession(false);
        mvc.perform(post(consulta + "/pix").session(sessao).header(csrf.getHeaderName(), token))
            .andExpect(status().isConflict());
        String adminUrl = "/admin/pedidos/" + p.id() + "/pagamento";
        mvc.perform(post(adminUrl).session(sessao).header(csrf.getHeaderName(), token)).andExpect(status().isUnauthorized());
        assertEquals(PENDENTE, checkout.consultar(p.referencia()).statusPagamento());
    }

    private void concorrer(Runnable a, Runnable b) throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var barreira = new CyclicBarrier(2);
            Callable<Boolean> executarA = () -> executar(barreira, a);
            Callable<Boolean> executarB = () -> executar(barreira, b);
            var primeiro = executor.submit(executarA);
            var segundo = executor.submit(executarB);
            assertTrue(primeiro.get(10, TimeUnit.SECONDS) | segundo.get(10, TimeUnit.SECONDS));
        }
    }

    private boolean executar(CyclicBarrier barreira, Runnable operacao) throws Exception {
        barreira.await(5, TimeUnit.SECONDS);
        try {
            operacao.run();
            return true;
        } catch (RegraNegocioException ex) {
            return false;
        }
    }
}
