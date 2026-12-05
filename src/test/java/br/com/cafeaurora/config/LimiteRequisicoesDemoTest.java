package br.com.cafeaurora.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;

class LimiteRequisicoesDemoTest {
    private static final class Relogio extends Clock {
        Instant agora = Instant.parse("2026-01-01T12:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return Clock.fixed(agora, zone); }
        public Instant instant() { return agora; }
    }
    private final Relogio clock = new Relogio();
    private final LimiteRequisicoesDemo filtro = new LimiteRequisicoesDemo(clock);

    private MockHttpServletResponse executar(String metodo, String caminho, String ip, String encaminhado) throws Exception {
        var request = new MockHttpServletRequest(metodo, caminho);
        request.setRemoteAddr(ip);
        if (encaminhado != null) request.addHeader("X-Forwarded-For", encaminhado);
        var response = new MockHttpServletResponse();
        filtro.doFilter(request, response, (req, res) -> ((jakarta.servlet.http.HttpServletResponse) res).setStatus(200));
        return response;
    }

    @Test void limitaLoginSemConfiarEmCabecalhoEReabreNaJanelaSeguinte() throws Exception {
        for (int i=0; i<8; i++) assertEquals(200, executar("POST","/admin/login","192.0.2.1",null).getStatus());
        var negada = executar("POST","/admin/login","192.0.2.1","198.51.100.2");
        assertEquals(429, negada.getStatus());
        assertEquals("60", negada.getHeader("Retry-After"));
        assertEquals("no-store", negada.getHeader("Cache-Control"));
        assertEquals(200, executar("GET","/admin/login","192.0.2.1",null).getStatus());
        clock.agora = clock.agora.plusSeconds(60);
        assertEquals(200, executar("POST","/admin/login","192.0.2.1",null).getStatus());
    }

    @Test void limiteGlobalImpedeEsgotamentoPorRotacaoDeEnderecos() throws Exception {
        for(int i=0;i<30;i++) assertEquals(200, executar("POST","/admin/login","192.0.2."+i,null).getStatus());
        assertEquals(429, executar("POST","/admin/login","198.51.100.1",null).getStatus());
    }

    @Test void pedidosAvaliacoesECotacoesPossuemLimitesIndependentes() throws Exception {
        for(int i=0;i<10;i++) assertEquals(200, executar("POST","/api/pedidos","192.0.2.1",null).getStatus());
        assertEquals(429, executar("POST","/api/pedidos","192.0.2.1",null).getStatus());
        for(int i=0;i<5;i++) assertEquals(200, executar("POST","/api/avaliacoes","192.0.2.1",null).getStatus());
        assertEquals(429, executar("POST","/api/avaliacoes","192.0.2.1",null).getStatus());
        assertEquals(200, executar("POST","/api/pedidos/cotacao","192.0.2.1",null).getStatus());
        assertEquals(200, executar("GET","/cardapio-cafe","192.0.2.1",null).getStatus());
    }

    @Test void protegeApiAdministrativaSemBloquearNavegacaoPublica() throws Exception {
        for(int i=0;i<30;i++) assertEquals(200, executar("GET","/api/admin/produtos","192.0.2.1",null).getStatus());
        assertEquals(429, executar("GET","/api/admin/produtos","192.0.2.1",null).getStatus());
        assertEquals(200, executar("GET","/","192.0.2.1",null).getStatus());
        assertEquals(200, executar("GET","/api/pedidos/consulta/ref","192.0.2.1",null).getStatus());
    }
}
