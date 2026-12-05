package br.com.cafeaurora.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import br.com.cafeaurora.service.CardapioService;
import br.com.cafeaurora.enums.TipoCardapio;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PaginaController {
    private final br.com.cafeaurora.pagamento.PagamentoService pagamentos;
    private final CardapioService cardapio;
    private final br.com.cafeaurora.service.AvaliacaoService avaliacoes;
    private final java.math.BigDecimal taxaEntrega;
    private boolean demoPublica;

    @org.springframework.beans.factory.annotation.Autowired
    void configurarAmbiente(org.springframework.core.env.Environment ambiente) {
        demoPublica = ambiente.acceptsProfiles(org.springframework.core.env.Profiles.of("demo"));
    }

    @org.springframework.web.bind.annotation.ModelAttribute("demoPublica")
    public boolean demoPublica() { return demoPublica; }
    public PaginaController(CardapioService cardapio, br.com.cafeaurora.service.AvaliacaoService avaliacoes,
        @org.springframework.beans.factory.annotation.Value("${cafe.pedido.taxa-entrega:7.00}") java.math.BigDecimal taxaEntrega,
        br.com.cafeaurora.pagamento.PagamentoService pagamentos) {
        this.pagamentos = pagamentos;
        this.cardapio = cardapio; this.avaliacoes=avaliacoes; this.taxaEntrega=taxaEntrega;
    }


    @GetMapping({"/", "/index", "/index.html"})
    public String inicio(Model model) {
        model.addAttribute("avaliacoes",avaliacoes.publicas());
        return "index";
    }

    @GetMapping({"/cardapio", "/cardapio.html"})
    public String cardapio() {
        return "cardapio";
    }

    @GetMapping({"/cardapio-cafe", "/cardapio-cafe.html"})
    public String cardapioCafe(Model model) {
        model.addAttribute("secoes", cardapio.listarPorTipo(TipoCardapio.CAFE));
        return "cardapio-cafe";
    }

    @GetMapping({"/cardapio-comidas", "/cardapio-comidas.html"})
    public String cardapioComidas(Model model) {
        model.addAttribute("secoes", cardapio.listarPorTipo(TipoCardapio.COMIDAS));
        return "cardapio-comidas";
    }

    @GetMapping({"/cardapio-drinks", "/cardapio-drinks.html"})
    public String cardapioDrinks(Model model) {
        model.addAttribute("secoes", cardapio.listarPorTipo(TipoCardapio.DRINKS));
        return "cardapio-drinks";
    }

    @GetMapping({"/localizacao", "/localizacao.html"})
    public String localizacao() {
        return "localizacao";
    }

    @GetMapping({"/finalizar-pedido", "/finalizar-pedido.html"})
    public String finalizarPedido(Model model) {
        model.addAttribute("pixDisponivel", pagamentos.pixDisponivel());
        if (demoPublica) {
            model.addAttribute("demoNome", br.com.cafeaurora.dto.DadosDemonstracao.NOME);
            model.addAttribute("demoTelefone", br.com.cafeaurora.dto.DadosDemonstracao.TELEFONE);
            model.addAttribute("demoEmail", br.com.cafeaurora.dto.DadosDemonstracao.EMAIL);
            model.addAttribute("demoEndereco", br.com.cafeaurora.dto.DadosDemonstracao.ENDERECO);
        }
        return "finalizar-pedido";
    }

    @GetMapping({"/pedido-confirmado", "/pedido-confirmado.html"})
    public String pedidoConfirmado() {
        return "pedido-confirmado";
    }

    @GetMapping({"/sacola-pedido", "/sacola-pedido.html"})
    public String sacolaPedido(Model model) {
        model.addAttribute("taxaEntregaCentavos", taxaEntrega.movePointRight(2).longValueExact());
        return "sacola-pedido";
    }
}
