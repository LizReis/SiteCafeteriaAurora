package br.com.cafeaurora.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Limites locais e limitados em memória para a única instância demonstrativa.
 * Não confia em cabeçalhos X-Forwarded-For fornecidos pelo cliente.
 */
@Component
@Profile("demo")
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class LimiteRequisicoesDemo extends OncePerRequestFilter {
    enum Tipo {
        LOGIN(8, 30), BASIC(30, 120), COTACAO(40, 180),
        PEDIDO(10, 60), AVALIACAO(5, 30), CONSULTA(120, 600), OUTRAS_ESCRITAS(20, 120);
        final int porEndereco, global;
        Tipo(int porEndereco, int global) { this.porEndereco = porEndereco; this.global = global; }
    }

    private static final class Janela {
        long minuto = Long.MIN_VALUE;
        int total;
        final Map<String, Integer> enderecos = new HashMap<>();
    }

    private final Map<Tipo, Janela> janelas = new EnumMap<>(Tipo.class);
    private final Clock clock;

    public LimiteRequisicoesDemo() { this(Clock.systemUTC()); }
    LimiteRequisicoesDemo(Clock clock) {
        this.clock = clock;
        for (var tipo : Tipo.values()) janelas.put(tipo, new Janela());
    }

    private synchronized boolean permitir(Tipo tipo, String endereco, long minuto) {
        var janela = janelas.get(tipo);
        if (janela.minuto != minuto) {
            janela.minuto = minuto;
            janela.total = 0;
            janela.enderecos.clear();
        }
        int usados = janela.enderecos.getOrDefault(endereco, 0);
        if (janela.total >= tipo.global || usados >= tipo.porEndereco) return false;
        janela.total++;
        janela.enderecos.put(endereco, usados + 1);
        return true;
    }

    private Tipo classificar(HttpServletRequest request) {
        String uri = request.getRequestURI().substring(request.getContextPath().length());
        // Normaliza parâmetros de caminho e barra final para não contornar limites.
        String caminho = uri.replaceAll(";[^/]*", "").replaceAll("/+$", "");
        boolean post = "POST".equals(request.getMethod());
        if (post && caminho.equals("/admin/login")) return Tipo.LOGIN;
        if (caminho.startsWith("/api/admin/") || caminho.equals("/api/admin")) return Tipo.BASIC;
        if (post && caminho.equals("/api/pedidos/cotacao")) return Tipo.COTACAO;
        if (post && caminho.equals("/api/pedidos")) return Tipo.PEDIDO;
        if (post && caminho.equals("/api/avaliacoes")) return Tipo.AVALIACAO;
        if (caminho.startsWith("/api/pedidos/consulta/"))
            return post ? Tipo.OUTRAS_ESCRITAS : Tipo.CONSULTA;
        return null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Tipo tipo = classificar(request);
        long segundos = clock.instant().getEpochSecond();
        if (tipo == null || permitir(tipo, request.getRemoteAddr(), Math.floorDiv(segundos, 60))) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(60 - Math.floorMod(segundos, 60)));
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"mensagem\":\"Limite temporário de requisições. Tente novamente em instantes.\"}");
    }
}
