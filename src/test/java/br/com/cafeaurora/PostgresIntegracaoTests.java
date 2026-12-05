package br.com.cafeaurora;

import br.com.cafeaurora.dto.*;
import br.com.cafeaurora.enums.*;
import br.com.cafeaurora.pagamento.PagamentoService;
import br.com.cafeaurora.repository.*;
import br.com.cafeaurora.service.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import static org.junit.jupiter.api.Assertions.*;

// Somente banco PostgreSQL descartável, explicitamente indicado para este teste.
@EnabledIfEnvironmentVariable(named = "CAFE_POSTGRES_TEST", matches = "true")
@ActiveProfiles({"postgres", "demo"})
@SpringBootTest(properties = {
    "spring.datasource.url=${CAFE_TEST_DB_URL}",
    "spring.datasource.username=${CAFE_TEST_DB_USER}",
    "spring.datasource.password=${CAFE_TEST_DB_PASSWORD}",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.flyway.enabled=true",
    "cafe.pix.agendador=false",
    "cafe.demo.retencao.agendador=false",
    "cafe.pix.atraso=0s",
    "cafe.admin.password=senha-exclusiva-para-testes"
})
class PostgresIntegracaoTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired CategoriaRepository categorias;
    @Autowired ProdutoRepository produtos;
    @Autowired CargaCardapioDev carga;
    @Autowired PedidoService pedidos;
    @Autowired AdminPedidoService admin;
    @Autowired PagamentoService pagamentos;
    @Autowired AvaliacaoService avaliacoes;
    @Autowired AvaliacaoRepository avaliacaoRepo;

    @Test void migracaoCatalogoPedidoPagamentoHistoricoEAvaliacaoComFoto() throws Exception {
        assertEquals("PostgreSQL", jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<String>)
            c -> c.getMetaData().getDatabaseProductName()));
        assertEquals(1L, jdbc.queryForObject(
            "select count(*) from flyway_schema_history where version='1' and success", Long.class));
        assertEquals(6, categorias.count());
        assertEquals(9, produtos.count());
        carga.carregar();
        assertEquals(9, produtos.count());

        var produto = produtos.findByAtivoTrueAndCategoria_AtivaTrueOrderByNomeAsc().getFirst();
        var itens = List.of(new ItemPedidoRequest(produto.getId(), 1));
        var cotacao = pedidos.cotar(new CotacaoRequest(TipoAtendimento.RETIRADA, itens));
        var req = new PedidoRequest("Cliente fictício", "11999999999", "demo@example.com",
            TipoAtendimento.RETIRADA, FormaPagamento.DINHEIRO, null, null, itens,
            cotacao.cotacao(), produto.getPreco().add(new BigDecimal("10.00")));
        var chave = UUID.randomUUID().toString();
        var pedido = pedidos.criar(req, chave);
        assertEquals(pedido.id(), pedidos.criar(req, chave).id());
        assertEquals(StatusPagamento.PENDENTE, pedido.statusPagamento());
        admin.atualizarStatus(pedido.id(), StatusPedido.EM_PREPARO);
        admin.atualizarStatus(pedido.id(), StatusPedido.PRONTO);
        assertThrows(br.com.cafeaurora.exception.RegraNegocioException.class,
            () -> admin.atualizarStatus(pedido.id(), StatusPedido.CONCLUIDO));
        pagamentos.confirmarPresencial(pedido.id(), "teste");
        admin.atualizarStatus(pedido.id(), StatusPedido.CONCLUIDO);
        assertEquals(StatusPedido.CONCLUIDO, pedidos.consultar(pedido.referencia()).status());
        assertEquals(StatusPagamento.CONFIRMADO, pedidos.consultar(pedido.referencia()).statusPagamento());
        assertEquals(4L, jdbc.queryForObject("select count(*) from historico_status_pedido where pedido_id=?", Long.class, pedido.id()));
        assertFalse(pagamentos.detalhar(pedido.id()).eventos().isEmpty());

        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", bytes));
        avaliacoes.registrar(new AvaliacaoRequest(pedido.referencia(), "Autor fictício", 5,
            "Avaliação de teste PostgreSQL", true),
            new MockMultipartFile("foto", "teste.png", "image/png", bytes.toByteArray()));
        var avaliacao = avaliacaoRepo.findAll().stream()
            .filter(a -> a.getPedido().getId().equals(pedido.id())).findFirst().orElseThrow();
        avaliacoes.moderar(avaliacao.getId(), StatusModeracao.APROVADA);
        var foto = avaliacoes.foto(avaliacao.getId(), false);
        assertEquals("image/jpeg", foto.tipoMime());
        assertTrue(foto.conteudo().length > 0);
        assertNotNull(ImageIO.read(new java.io.ByteArrayInputStream(foto.conteudo())));
    }

    @Test void pixDemonstrativoNoPostgresNaoRealizaCobrancaReal() {
        assertTrue(pagamentos.pixDisponivel());
        var produto = produtos.findByAtivoTrueAndCategoria_AtivaTrueOrderByNomeAsc().getFirst();
        var itens = List.of(new ItemPedidoRequest(produto.getId(), 1));
        var cotacao = pedidos.cotar(new CotacaoRequest(TipoAtendimento.RETIRADA, itens));
        var req = new PedidoRequest("Cliente fictício", "11999999999", "demo@example.com",
            TipoAtendimento.RETIRADA, FormaPagamento.PIX, null, null, itens, cotacao.cotacao());
        var pedido = pedidos.criar(req, UUID.randomUUID().toString());
        assertEquals(StatusPagamento.PENDENTE, pedido.statusPagamento());
        assertEquals(StatusCobrancaPix.AGUARDANDO, pedido.pix().status());
        assertTrue(pedido.pix().codigoDemonstrativo().startsWith("DEMONSTRACAO-SEM-VALOR-"));
        pagamentos.reconciliar(pedido.id());
        pagamentos.reconciliar(pedido.id());
        var confirmado = pedidos.consultar(pedido.referencia());
        assertEquals(StatusPagamento.CONFIRMADO, confirmado.statusPagamento());
        assertEquals(StatusCobrancaPix.CONFIRMADA, confirmado.pix().status());
        assertEquals(2, pagamentos.detalhar(pedido.id()).eventos().size());
        assertEquals("DEMONSTRACAO", pagamentos.detalhar(pedido.id()).cobrancas().getFirst().getGateway());
    }

    @Test void demoDescartaDadosPessoaisEnviadosDiretamenteAoServico() {
        var produto = produtos.findByAtivoTrueAndCategoria_AtivaTrueOrderByNomeAsc().getFirst();
        var itens = List.of(new ItemPedidoRequest(produto.getId(), 1));
        var cotacao = pedidos.cotar(new CotacaoRequest(TipoAtendimento.ENTREGA, itens));
        var req = new PedidoRequest("Nome que não deve ser salvo", "11912345678", "privado@example.com",
            TipoAtendimento.ENTREGA, FormaPagamento.DINHEIRO,
            new EnderecoRequest("01310000", "Endereço que não deve ser salvo", "123", "Complemento", "Bairro"),
            "Observação privada", itens, cotacao.cotacao());
        var chave = UUID.randomUUID().toString();
        var pedido = pedidos.criar(req, chave);
        var salvo = admin.detalhar(pedido.id());
        assertEquals(DadosDemonstracao.NOME, salvo.cliente());
        assertEquals(DadosDemonstracao.TELEFONE, salvo.telefone());
        assertEquals(DadosDemonstracao.EMAIL, salvo.email());
        assertEquals(DadosDemonstracao.ENDERECO.formatado(), salvo.endereco());
        assertNull(salvo.observacoes());
        assertEquals(DadosDemonstracao.ENDERECO.formatado(), pedido.enderecoEntrega());
        assertEquals(pedido.id(), pedidos.criar(DadosDemonstracao.normalizar(req), chave).id());
    }

    @Autowired org.springframework.web.context.WebApplicationContext context;

    @Test void checkoutPublicoExibeDadosFicticiosPreenchidos() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context).build();
        var html = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/finalizar-pedido"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(html.contains("Cliente demonstrativo"));
        assertTrue(html.contains("cliente@example.invalid"));
        assertTrue(html.contains("Rua Demonstrativa"));
        assertTrue(html.contains("readonly"));
        assertTrue(html.contains("Nenhum pagamento ou entrega será realizado."));
    }

    @Autowired CotacaoPedidoRepository cotacoes;
    @Autowired LimpezaCotacoesDemo limpeza;

    @Test void limpaSomenteCotacoesAntigasSemAfetarPedidos() {
        var agora = java.time.Instant.now();
        String antiga = "a".repeat(64), recente = "b".repeat(64), valida = "c".repeat(64);
        String resumo = "d".repeat(64);
        cotacoes.saveAndFlush(new br.com.cafeaurora.model.CotacaoPedido(antiga,resumo,agora.minusSeconds(7200)));
        cotacoes.saveAndFlush(new br.com.cafeaurora.model.CotacaoPedido(recente,resumo,agora.minusSeconds(60)));
        cotacoes.saveAndFlush(new br.com.cafeaurora.model.CotacaoPedido(valida,resumo,agora.plusSeconds(900)));
        Long pedidosAntes = jdbc.queryForObject("select count(*) from pedidos", Long.class);
        limpeza.limpar();
        assertFalse(cotacoes.existsById(antiga));
        assertTrue(cotacoes.existsById(recente));
        assertTrue(cotacoes.existsById(valida));
        assertEquals(pedidosAntes, jdbc.queryForObject("select count(*) from pedidos", Long.class));
    }

    @Autowired PedidoRepository pedidoRepo;
    @Autowired AvaliacaoFotoRepository fotoRepo;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Test void capacidadeDemoPreservaRegistrosELimitaNovosQuandoCheia() {
        var produto = produtos.findByAtivoTrueAndCategoria_AtivaTrueOrderByNomeAsc().getFirst();
        var itens = List.of(new ItemPedidoRequest(produto.getId(), 1));
        var cotacao = pedidos.cotar(new CotacaoRequest(TipoAtendimento.RETIRADA, itens));
        var req = new PedidoRequest("Cliente fictício","11999999999","demo@example.com",
            TipoAtendimento.RETIRADA,FormaPagamento.DINHEIRO,null,null,itens,cotacao.cotacao());
        var pedido = pedidos.criar(req, UUID.randomUUID().toString());
        long antes = pedidoRepo.count();
        var quota = new CapacidadeDemo(jdbc,pedidoRepo,fotoRepo,1,1);
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        assertThrows(br.com.cafeaurora.exception.CapacidadeDemoException.class, () ->
            tx.executeWithoutResult(status -> {
                quota.bloquearCriacaoPedido();
                quota.verificarNovoPedido();
            }));
        assertEquals(antes,pedidoRepo.count());
        assertEquals(pedido.id(), pedidos.consultar(pedido.referencia()).id());
    }

    @Test void fotoExcessivaNaDemoNaoConsomeAvaliacao() {
        var produto = produtos.findByAtivoTrueAndCategoria_AtivaTrueOrderByNomeAsc().getFirst();
        var itens = List.of(new ItemPedidoRequest(produto.getId(), 1));
        var cotacao = pedidos.cotar(new CotacaoRequest(TipoAtendimento.RETIRADA, itens));
        var pedido = pedidos.criar(new PedidoRequest("Cliente fictício","11999999999","demo@example.com",
            TipoAtendimento.RETIRADA,FormaPagamento.DINHEIRO,null,null,itens,cotacao.cotacao()),UUID.randomUUID().toString());
        admin.atualizarStatus(pedido.id(),StatusPedido.EM_PREPARO);
        admin.atualizarStatus(pedido.id(),StatusPedido.PRONTO);
        pagamentos.confirmarPresencial(pedido.id(),"teste");
        admin.atualizarStatus(pedido.id(),StatusPedido.CONCLUIDO);
        var req = new AvaliacaoRequest(pedido.referencia(),"Autor fictício",5,"Avaliação demonstrativa",true);
        var grande = new MockMultipartFile("foto","teste.png","image/png",new byte[1024*1024+1]);
        assertThrows(br.com.cafeaurora.exception.EntradaInvalidaException.class, () -> avaliacoes.registrar(req,grande));
        assertFalse(avaliacaoRepo.existsByPedidoId(pedido.id()));
        avaliacoes.registrar(req,null);
        assertTrue(avaliacaoRepo.existsByPedidoId(pedido.id()));
    }

    @Autowired ExclusaoPedidoDemo exclusaoPedidoDemo;

    @Test void exclusaoDemoRemoveDependenciasELargeObjectAtomicamente() throws Exception {
        var produto = produtos.findByAtivoTrueAndCategoria_AtivaTrueOrderByNomeAsc().getFirst();
        var itens = List.of(new ItemPedidoRequest(produto.getId(), 1));
        var cotacao = pedidos.cotar(new CotacaoRequest(TipoAtendimento.RETIRADA, itens));
        var pedido = pedidos.criar(new PedidoRequest("Cliente fictício","11999999999","demo@example.com",
            TipoAtendimento.RETIRADA,FormaPagamento.PIX,null,null,itens,cotacao.cotacao()),UUID.randomUUID().toString());
        pagamentos.reconciliar(pedido.id());
        admin.atualizarStatus(pedido.id(),StatusPedido.EM_PREPARO);
        admin.atualizarStatus(pedido.id(),StatusPedido.PRONTO);
        admin.atualizarStatus(pedido.id(),StatusPedido.CONCLUIDO);

        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(4,4,BufferedImage.TYPE_INT_RGB),"png",bytes));
        avaliacoes.registrar(new AvaliacaoRequest(pedido.referencia(),"Autor fictício",5,
            "Avaliação para teste de exclusão",true),
            new MockMultipartFile("foto","teste.png","image/png",bytes.toByteArray()));
        Long avaliacaoId = jdbc.queryForObject("select id from avaliacoes where pedido_id=?",Long.class,pedido.id());
        avaliacoes.moderar(avaliacaoId,StatusModeracao.APROVADA);
        Long oid = jdbc.queryForObject("select conteudo::bigint from avaliacoes_fotos where avaliacao_id=?",
            Long.class,avaliacaoId);
        assertEquals(1L, jdbc.queryForObject("select count(*) from pg_largeobject_metadata where oid::bigint=?",
            Long.class,oid));

        // Outro pedido e o catálogo devem permanecer intactos.
        var outraCotacao = pedidos.cotar(new CotacaoRequest(TipoAtendimento.RETIRADA,itens));
        var outro = pedidos.criar(new PedidoRequest("Cliente fictício","11999999999","demo@example.com",
            TipoAtendimento.RETIRADA,FormaPagamento.DINHEIRO,null,null,itens,outraCotacao.cotacao()),UUID.randomUUID().toString());
        long totalCategorias = categorias.count(), totalProdutos = produtos.count();
        var tabelas = List.of("itens_pedido","historico_status_pedido","cobranca_pix","evento_financeiro","avaliacoes");
        var contagens = new java.util.LinkedHashMap<String,Long>();
        for (String tabela : tabelas) {
            long quantidade = jdbc.queryForObject("select count(*) from "+tabela+" where pedido_id=?",Long.class,pedido.id());
            assertTrue(quantidade>0,tabela);
            contagens.put(tabela,quantidade);
        }
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);

        // Sem transação explícita, a operação deve ser recusada.
        assertThrows(org.springframework.transaction.IllegalTransactionStateException.class,
            () -> exclusaoPedidoDemo.excluir(pedido.id()));

        // Rollback deve restaurar inclusive o Large Object removido.
        tx.executeWithoutResult(status -> {
            assertTrue(exclusaoPedidoDemo.excluir(pedido.id()));
            assertEquals(0L,jdbc.queryForObject("select count(*) from pg_largeobject_metadata where oid::bigint=?",
                Long.class,oid));
            status.setRollbackOnly();
        });
        assertTrue(pedidoRepo.existsById(pedido.id()));
        for (var entrada : contagens.entrySet())
            assertEquals(entrada.getValue(),jdbc.queryForObject("select count(*) from "+entrada.getKey()+" where pedido_id=?",
                Long.class,pedido.id()),entrada.getKey());
        assertTrue(avaliacoes.foto(avaliacaoId,false).conteudo().length>0);
        assertEquals(1L,jdbc.queryForObject("select count(*) from pg_largeobject_metadata where oid::bigint=?",
            Long.class,oid));

        tx.executeWithoutResult(status -> assertTrue(exclusaoPedidoDemo.excluir(pedido.id())));
        assertFalse(pedidoRepo.existsById(pedido.id()));
        for (String tabela : tabelas)
            assertEquals(0L,jdbc.queryForObject("select count(*) from "+tabela+" where pedido_id=?",Long.class,pedido.id()),tabela);
        assertEquals(0L,jdbc.queryForObject("select count(*) from avaliacoes_fotos where avaliacao_id=?",Long.class,avaliacaoId));
        assertEquals(0L,jdbc.queryForObject("select count(*) from pg_largeobject_metadata where oid::bigint=?",Long.class,oid));
        assertTrue(pedidoRepo.existsById(outro.id()));
        assertEquals(outro.id(),pedidos.consultar(outro.referencia()).id());
        assertEquals(totalCategorias,categorias.count());
        assertEquals(totalProdutos,produtos.count());
        assertTrue(produtos.existsById(produto.getId()));
        tx.executeWithoutResult(status -> assertFalse(exclusaoPedidoDemo.excluir(pedido.id())));
    }

    @Test void exclusaoDemoSemFotoESemAvaliacao() {
        var produto = produtos.findByAtivoTrueAndCategoria_AtivaTrueOrderByNomeAsc().getFirst();
        var itens = List.of(new ItemPedidoRequest(produto.getId(),1));
        var cotacao = pedidos.cotar(new CotacaoRequest(TipoAtendimento.RETIRADA,itens));
        var pedido = pedidos.criar(new PedidoRequest("Cliente fictício","11999999999","demo@example.com",
            TipoAtendimento.RETIRADA,FormaPagamento.DINHEIRO,null,null,itens,cotacao.cotacao()),UUID.randomUUID().toString());
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> assertTrue(exclusaoPedidoDemo.excluir(pedido.id())));
        assertFalse(pedidoRepo.existsById(pedido.id()));
        assertTrue(produtos.existsById(produto.getId()));
    }

    @Autowired RetencaoPedidosDemo retencaoDemo;

    private PedidoResponse pedidoRetencao(FormaPagamento forma) {
        var produto=produtos.findByAtivoTrueAndCategoria_AtivaTrueOrderByNomeAsc().getFirst();
        var itens=List.of(new ItemPedidoRequest(produto.getId(),1));
        var cotacao=pedidos.cotar(new CotacaoRequest(TipoAtendimento.RETIRADA,itens));
        return pedidos.criar(new PedidoRequest("Cliente fictício","11999999999","demo@example.com",
            TipoAtendimento.RETIRADA,forma,null,null,itens,cotacao.cotacao()),UUID.randomUUID().toString());
    }

    private void envelhecerPedido(Long id, java.time.Instant data) {
        var ts=java.sql.Timestamp.from(data);
        jdbc.update("update pedidos set criado_em=? where id=?",ts,id);
        jdbc.update("update historico_status_pedido set alterado_em=? where pedido_id=?",ts,id);
        jdbc.update("update evento_financeiro set ocorrido_em=? where pedido_id=?",ts,id);
        jdbc.update("update cobranca_pix set criado_em=? where pedido_id=?",ts,id);
        jdbc.update("update cobranca_pix set confirmado_em=? where pedido_id=? and confirmado_em is not null",ts,id);
    }

    private Long avaliarRetencao(PedidoResponse pedido) {
        admin.atualizarStatus(pedido.id(),StatusPedido.EM_PREPARO);
        admin.atualizarStatus(pedido.id(),StatusPedido.PRONTO);
        pagamentos.confirmarPresencial(pedido.id(),"teste");
        admin.atualizarStatus(pedido.id(),StatusPedido.CONCLUIDO);
        avaliacoes.registrar(new AvaliacaoRequest(pedido.referencia(),"Autor fictício",5,
            "Avaliação para testar retenção",true),null);
        return jdbc.queryForObject("select id from avaliacoes where pedido_id=?",Long.class,pedido.id());
    }

    @Test void retencaoUsaUltimaAtividadeEPrazoExatoSemAfetarCatalogo() {
        var agora=java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var corte=agora.minus(7,java.time.temporal.ChronoUnit.DAYS);
        var vencido=pedidoRetencao(FormaPagamento.DINHEIRO);
        var recente=pedidoRetencao(FormaPagamento.DINHEIRO);
        var statusRecente=pedidoRetencao(FormaPagamento.DINHEIRO);
        var financeiroRecente=pedidoRetencao(FormaPagamento.PIX);
        envelhecerPedido(vencido.id(),corte);
        envelhecerPedido(recente.id(),corte.plusSeconds(1));
        envelhecerPedido(statusRecente.id(),corte.minusSeconds(1));
        admin.atualizarStatus(statusRecente.id(),StatusPedido.EM_PREPARO);
        envelhecerPedido(financeiroRecente.id(),corte.minusSeconds(1));
        pagamentos.reconciliar(financeiroRecente.id());
        // Mesmo que ainda não tenha reconciliado, a data da última tentativa Pix protege o pedido.
        jdbc.update("update cobranca_pix set criado_em=? where pedido_id=?",
            java.sql.Timestamp.from(corte.plusSeconds(1)),financeiroRecente.id());
        long totalCategorias=categorias.count(),totalProdutos=produtos.count();
        var resultado=retencaoDemo.limparLote(agora);
        assertEquals(0,resultado.falhas());
        assertFalse(pedidoRepo.existsById(vencido.id()));
        assertTrue(pedidoRepo.existsById(recente.id()));
        assertTrue(pedidoRepo.existsById(statusRecente.id()));
        assertTrue(pedidoRepo.existsById(financeiroRecente.id()));
        assertEquals(totalCategorias,categorias.count());
        assertEquals(totalProdutos,produtos.count());
    }

    @Test void retencaoPreservaAprovadasEAplicaPrazoDeEnvioOuRejeicao() {
        var agora=java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var corte=agora.minus(7,java.time.temporal.ChronoUnit.DAYS);
        var velha=java.sql.Timestamp.from(corte.minusSeconds(1));
        var nova=java.sql.Timestamp.from(corte.plusSeconds(1));
        var aprovada=pedidoRetencao(FormaPagamento.DINHEIRO);
        var pendente=pedidoRetencao(FormaPagamento.DINHEIRO);
        var rejeitada=pedidoRetencao(FormaPagamento.DINHEIRO);
        var rejeitadaRecente=pedidoRetencao(FormaPagamento.DINHEIRO);
        var pendenteRecente=pedidoRetencao(FormaPagamento.DINHEIRO);
        Long a=avaliarRetencao(aprovada),p=avaliarRetencao(pendente),r=avaliarRetencao(rejeitada),
            rr=avaliarRetencao(rejeitadaRecente),pr=avaliarRetencao(pendenteRecente);
        avaliacoes.moderar(a,StatusModeracao.APROVADA);
        avaliacoes.moderar(r,StatusModeracao.REJEITADA);
        avaliacoes.moderar(rr,StatusModeracao.REJEITADA);
        for (var pedido : List.of(aprovada,pendente,rejeitada,rejeitadaRecente,pendenteRecente))
            envelhecerPedido(pedido.id(),corte.minusSeconds(2));
        for (Long id : List.of(a,p,r,rr))
            jdbc.update("update avaliacoes set criada_em=? where id=?",velha,id);
        jdbc.update("update avaliacoes set criada_em=? where id=?",nova,pr);
        jdbc.update("update avaliacoes set moderada_em=? where id in (?,?)",velha,a,r);
        jdbc.update("update avaliacoes set moderada_em=? where id=?",nova,rr);

        var resultado=retencaoDemo.limparLote(agora);
        assertEquals(0,resultado.falhas());
        assertTrue(pedidoRepo.existsById(aprovada.id()));
        assertTrue(avaliacaoRepo.existsById(a));
        assertFalse(pedidoRepo.existsById(pendente.id()));
        assertFalse(avaliacaoRepo.existsById(p));
        assertFalse(pedidoRepo.existsById(rejeitada.id()));
        assertFalse(avaliacaoRepo.existsById(r));
        assertTrue(pedidoRepo.existsById(rejeitadaRecente.id()));
        assertTrue(pedidoRepo.existsById(pendenteRecente.id()));
        assertEquals(0,retencaoDemo.limparLote(agora).removidos());
    }

    private Long avaliarComFotoRetencao(PedidoResponse pedido) throws Exception {
        admin.atualizarStatus(pedido.id(),StatusPedido.EM_PREPARO);
        admin.atualizarStatus(pedido.id(),StatusPedido.PRONTO);
        pagamentos.confirmarPresencial(pedido.id(),"teste");
        admin.atualizarStatus(pedido.id(),StatusPedido.CONCLUIDO);
        var bytes=new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(4,4,BufferedImage.TYPE_INT_RGB),"png",bytes));
        avaliacoes.registrar(new AvaliacaoRequest(pedido.referencia(),"Autor fictício",5,
            "Avaliação com foto para ranking",true),
            new MockMultipartFile("foto","teste.png","image/png",bytes.toByteArray()));
        return jdbc.queryForObject("select id from avaliacoes where pedido_id=?",Long.class,pedido.id());
    }

    private void removerFixturesRanking(List<Long> ids) {
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        for (Long id : ids)
            tx.executeWithoutResult(s -> exclusaoPedidoDemo.excluir(id));
    }

    @Test void rankingDemoPreservaDezMaisRecentesETrocaSomenteNaAprovacao() throws Exception {
        var ids=new java.util.ArrayList<Long>();
        var avaliacoesIds=new java.util.ArrayList<Long>();
        var base=java.time.Instant.now().plusSeconds(600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        try {
            // Datas iguais testam desempate por ID; demais dados da suíte são anteriores.
            var ts=java.sql.Timestamp.from(base);
            for(int i=0;i<10;i++) {
                var pedido=pedidoRetencao(FormaPagamento.DINHEIRO);
                ids.add(pedido.id());
                Long id=i==0 ? avaliarComFotoRetencao(pedido) : avaliarRetencao(pedido);
                avaliacoesIds.add(id);
                jdbc.update("update avaliacoes set criada_em=? where id=?",ts,id);
                avaliacoes.moderar(id,StatusModeracao.APROVADA);
            }
            var ordem=new java.util.ArrayList<>(avaliacoesIds);
            java.util.Collections.reverse(ordem);
            assertEquals(ordem,avaliacoes.publicas().stream().map(AvaliacaoPublica::id).toList());
            var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context).build();
            var home=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(10,home.split("class=\"polaroid-card",-1).length-1);
            assertEquals(10,home.split("class=\"dot\"",-1).length-1);
            assertTrue(home.contains("data-demo=\"true\""));
            Long fotoOid=jdbc.queryForObject("select conteudo::bigint from avaliacoes_fotos where avaliacao_id=?",
                Long.class,avaliacoesIds.getFirst());
            var novo=pedidoRetencao(FormaPagamento.DINHEIRO);
            ids.add(novo.id());
            Long novoId=avaliarRetencao(novo);
            jdbc.update("update avaliacoes set criada_em=? where id=?",ts,novoId);
            assertEquals(ordem,avaliacoes.publicas().stream().map(AvaliacaoPublica::id).toList());
            avaliacoes.moderar(novoId,StatusModeracao.REJEITADA);
            assertTrue(pedidoRepo.existsById(ids.getFirst()));
            assertEquals(ordem,avaliacoes.publicas().stream().map(AvaliacaoPublica::id).toList());

            // Aprovação seguida de rollback deve preservar inclusive o objeto da foto antiga.
            var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            tx.executeWithoutResult(s -> {
                avaliacoes.moderar(novoId,StatusModeracao.APROVADA);
                assertEquals(0L,jdbc.queryForObject("select count(*) from pedidos where id=?",Long.class,ids.getFirst()));
                s.setRollbackOnly();
            });
            assertTrue(pedidoRepo.existsById(ids.getFirst()));
            assertTrue(avaliacoes.foto(avaliacoesIds.getFirst(),false).conteudo().length>0);
            assertEquals(ordem,avaliacoes.publicas().stream().map(AvaliacaoPublica::id).toList());

            avaliacoes.moderar(novoId,StatusModeracao.APROVADA);
            ordem.removeLast();
            ordem.addFirst(novoId);
            assertEquals(ordem,avaliacoes.publicas().stream().map(AvaliacaoPublica::id).toList());
            assertFalse(pedidoRepo.existsById(ids.getFirst()));
            assertFalse(avaliacaoRepo.existsById(avaliacoesIds.getFirst()));
            assertEquals(0L,jdbc.queryForObject("select count(*) from pg_largeobject_metadata where oid::bigint=?",Long.class,fotoOid));
            assertEquals(10L,jdbc.queryForObject("select count(*) from avaliacoes where status_moderacao='APROVADA'",Long.class));
            for(Long id:ids.subList(1,ids.size())) assertTrue(pedidoRepo.existsById(id));
        } finally {
            removerFixturesRanking(ids);
        }
    }

    @Test void rankingDemoRecuperaExcedentesLegadosSemRemoverPendentes() {
        var ids=new java.util.ArrayList<Long>();
        var aprovadas=new java.util.ArrayList<Long>();
        var base=java.time.Instant.now().plusSeconds(1200).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        try {
            for(int i=0;i<12;i++) {
                var pedido=pedidoRetencao(FormaPagamento.DINHEIRO);
                ids.add(pedido.id());
                Long id=avaliarRetencao(pedido);
                aprovadas.add(id);
                // Simula dados anteriores à política, sem passar pela nova moderação.
                jdbc.update("update avaliacoes set status_moderacao='APROVADA', criada_em=?, moderada_em=? where id=?",
                    java.sql.Timestamp.from(base.plusSeconds(i)),java.sql.Timestamp.from(base.plusSeconds(i)),id);
            }
            var pendente=pedidoRetencao(FormaPagamento.DINHEIRO);
            ids.add(pendente.id());
            Long pendenteId=avaliarRetencao(pendente);
            assertTrue(retencaoDemo.limparExcedentesLote().removidos()>=2);
            assertFalse(pedidoRepo.existsById(ids.get(0)));
            assertFalse(pedidoRepo.existsById(ids.get(1)));
            assertTrue(pedidoRepo.existsById(pendente.id()));
            assertTrue(avaliacaoRepo.existsById(pendenteId));
            var esperadas=new java.util.ArrayList<>(aprovadas.subList(2,12));
            java.util.Collections.reverse(esperadas);
            assertEquals(esperadas,avaliacoes.publicas().stream().map(AvaliacaoPublica::id).toList());
            assertEquals(0,retencaoDemo.limparExcedentesLote().removidos());
        } finally {
            removerFixturesRanking(ids);
        }
    }

    @Test void paginasDemoMostramAvisosDeRetencao() throws Exception {
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context).build();
        var confirmacao=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/pedido-confirmado"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(confirmacao.contains("id=\"retention-notice\""));
        assertTrue(confirmacao.contains("10 avaliações aprovadas mais recentes"));
        assertTrue(confirmacao.contains("data-demo=\"true\""));
        var checkout=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/finalizar-pedido"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(checkout.contains("Os registros demonstrativos são temporários."));
    }

    @Test void aprovacoesConcorrentesMantemRankingExato() throws Exception {
        var ids=new java.util.ArrayList<Long>();
        var avaliacoesIds=new java.util.ArrayList<Long>();
        var base=java.time.Instant.now().plusSeconds(1800).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(3);
        try {
            for(int i=0;i<12;i++) {
                var pedido=pedidoRetencao(FormaPagamento.DINHEIRO);
                ids.add(pedido.id());
                Long id=avaliarRetencao(pedido);
                avaliacoesIds.add(id);
                jdbc.update("update avaliacoes set criada_em=? where id=?",java.sql.Timestamp.from(base.plusSeconds(i)),id);
                if(i<9) avaliacoes.moderar(id,StatusModeracao.APROVADA);
            }
            var prontas=new java.util.concurrent.CountDownLatch(3);
            var inicio=new java.util.concurrent.CountDownLatch(1);
            var futuros=new java.util.ArrayList<java.util.concurrent.Future<Void>>();
            for(Long id:avaliacoesIds.subList(9,12)) {
                futuros.add(pool.submit(() -> {
                    prontas.countDown();
                    if(!inicio.await(10,java.util.concurrent.TimeUnit.SECONDS))
                        throw new IllegalStateException("Barreira de aprovação não liberada");
                    avaliacoes.moderar(id,StatusModeracao.APROVADA);
                    return null;
                }));
            }
            try {
                assertTrue(prontas.await(10,java.util.concurrent.TimeUnit.SECONDS));
            } finally { inicio.countDown(); }
            for(var futuro:futuros) futuro.get(30,java.util.concurrent.TimeUnit.SECONDS);
            var esperadas=new java.util.ArrayList<>(avaliacoesIds.subList(2,12));
            java.util.Collections.reverse(esperadas);
            assertEquals(esperadas,avaliacoes.publicas().stream().map(AvaliacaoPublica::id).toList());
            assertEquals(10L,jdbc.queryForObject("select count(*) from avaliacoes where status_moderacao='APROVADA'",Long.class));
            assertFalse(pedidoRepo.existsById(ids.get(0)));
            assertFalse(pedidoRepo.existsById(ids.get(1)));
            for(Long id:ids.subList(2,12)) assertTrue(pedidoRepo.existsById(id));

            // Uma aprovação tardia de avaliação mais antiga que todas as dez
            // não deve expulsar uma das mais recentes.
            var antigo=pedidoRetencao(FormaPagamento.DINHEIRO);
            ids.add(antigo.id());
            Long antigoId=avaliarRetencao(antigo);
            jdbc.update("update avaliacoes set criada_em=? where id=?",java.sql.Timestamp.from(base.minusSeconds(1)),antigoId);
            avaliacoes.moderar(antigoId,StatusModeracao.APROVADA);
            assertFalse(pedidoRepo.existsById(antigo.id()));
            assertEquals(esperadas,avaliacoes.publicas().stream().map(AvaliacaoPublica::id).toList());
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(35,java.util.concurrent.TimeUnit.SECONDS));
            removerFixturesRanking(ids);
        }
    }

    private void aguardarLimpezaBloqueada() {
        // Observa a espera real no PostgreSQL, sem supor que uma pausa fixa
        // seja suficiente para a outra thread chegar ao lock.
        long fim=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<fim) {
            var esperando=jdbc.queryForObject("""
                select count(*) from pg_locks
                where locktype='advisory' and database=(select oid from pg_database where datname=current_database())
                and classid=817204 and objid=3 and objsubid=2 and not granted
                """,Long.class);
            if(esperando!=null && esperando>0) return;
            try { Thread.sleep(25); }
            catch(InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Teste interrompido",ex);
            }
        }
        fail("A limpeza não chegou ao lock compartilhado de retenção");
    }

    @Test void limpezaRevalidaAvaliacaoAprovadaEnquantoAguardavaLock() throws Exception {
        var pedido=pedidoRetencao(FormaPagamento.DINHEIRO);
        Long id=avaliarRetencao(pedido);
        var agora=java.time.Instant.now();
        var dataAntiga=agora.minus(8,java.time.temporal.ChronoUnit.DAYS);
        envelhecerPedido(pedido.id(),dataAntiga);
        jdbc.update("update avaliacoes set criada_em=? where id=?",java.sql.Timestamp.from(dataAntiga),id);
        // As fixtures de ranking são removidas ao terminar cada teste.
        // Garante que esta aprovação não seja excedente no cenário isolado.
        var pool=java.util.concurrent.Executors.newSingleThreadExecutor();
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        try {
            var futuro=tx.execute(s -> {
                retencaoDemo.bloquearModeracao(id);
                var tarefa=pool.submit(() -> retencaoDemo.limparLote(agora));
                aguardarLimpezaBloqueada();
                avaliacoes.moderar(id,StatusModeracao.APROVADA);
                return tarefa;
            });
            assertNotNull(futuro);
            assertEquals(0,futuro.get(30,java.util.concurrent.TimeUnit.SECONDS).falhas());
            assertTrue(pedidoRepo.existsById(pedido.id()));
            assertEquals(StatusModeracao.APROVADA,avaliacaoRepo.findById(id).orElseThrow().getStatusModeracao());
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(35,java.util.concurrent.TimeUnit.SECONDS));
            removerFixturesRanking(List.of(pedido.id()));
        }
    }

    @Test void limpezaRevalidaAtividadeDoPedidoEnquantoAguardavaLock() throws Exception {
        var pedido=pedidoRetencao(FormaPagamento.DINHEIRO);
        var agora=java.time.Instant.now();
        envelhecerPedido(pedido.id(),agora.minus(8,java.time.temporal.ChronoUnit.DAYS));
        var pool=java.util.concurrent.Executors.newSingleThreadExecutor();
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        try {
            var futuro=tx.execute(s -> {
                jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) con -> {
                    try(var stmt=con.prepareStatement("select pg_advisory_xact_lock(817204,3)")) {
                        stmt.execute();
                    }
                    return null;
                });
                var tarefa=pool.submit(() -> retencaoDemo.limparLote(agora));
                aguardarLimpezaBloqueada();
                admin.atualizarStatus(pedido.id(),StatusPedido.EM_PREPARO);
                return tarefa;
            });
            assertNotNull(futuro);
            assertEquals(0,futuro.get(30,java.util.concurrent.TimeUnit.SECONDS).falhas());
            assertEquals(StatusPedido.EM_PREPARO,pedidos.consultar(pedido.referencia()).status());
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(35,java.util.concurrent.TimeUnit.SECONDS));
            removerFixturesRanking(List.of(pedido.id()));
        }
    }

    @Test void agendadorExecutaManutencaoERetomaAposReinicio() {
        var ids=new java.util.ArrayList<Long>();
        try {
            var primeiro=pedidoRetencao(FormaPagamento.DINHEIRO);
            ids.add(primeiro.id());
            envelhecerPedido(primeiro.id(),java.time.Instant.now().minus(8,java.time.temporal.ChronoUnit.DAYS));
            var agendador=new RetencaoPedidosAgendador(retencaoDemo);
            agendador.verificar();
            assertFalse(pedidoRepo.existsById(primeiro.id()));
            var segundo=pedidoRetencao(FormaPagamento.DINHEIRO);
            ids.add(segundo.id());
            envelhecerPedido(segundo.id(),java.time.Instant.now().minus(8,java.time.temporal.ChronoUnit.DAYS));
            agendador.verificar();
            assertTrue(pedidoRepo.existsById(segundo.id()));
            new RetencaoPedidosAgendador(retencaoDemo).verificar();
            assertFalse(pedidoRepo.existsById(segundo.id()));
        } finally {
            removerFixturesRanking(ids);
        }
    }
}
