package br.com.cafeaurora.controller;
import br.com.cafeaurora.dto.*;
import br.com.cafeaurora.service.PedidoService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.Map;
@RestController
@RequestMapping("/api/pedidos")
public class PedidoController {
    private final PedidoService pedidos;
    private final br.com.cafeaurora.pagamento.PagamentoService pagamentos;
    public PedidoController(PedidoService pedidos, br.com.cafeaurora.pagamento.PagamentoService pagamentos) {
        this.pedidos=pedidos;
        this.pagamentos=pagamentos;
    }

    @PostMapping("/consulta/{referencia}/pix")
    public ResponseEntity<PedidoResponse> tentarPix(@PathVariable String referencia) {
        pagamentos.tentarNovamente(referencia);
        return consultar(referencia);
    }
    @PostMapping("/cotacao")
    public ResponseEntity<CotacaoResponse> cotar(@Valid @RequestBody CotacaoRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(pedidos.cotar(request));
    }
    @PostMapping
    public ResponseEntity<PedidoResponse> criar(@Valid @RequestBody PedidoRequest request,
        @RequestHeader(name="Idempotency-Key",required=false) String chave) {
        var resposta=pedidos.criar(request,chave);
        return ResponseEntity.created(URI.create("/api/pedidos/consulta/"+resposta.referencia()))
            .cacheControl(CacheControl.noStore()).body(resposta);
    }
    @GetMapping("/csrf")
    public ResponseEntity<Map<String, String>> csrf(CsrfToken csrf) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(Map.of("header", csrf.getHeaderName(), "token", csrf.getToken()));
    }

    @PostMapping("/consulta/{referencia}/confirmar-entrega")
    public ResponseEntity<Void> confirmarEntrega(@PathVariable String referencia) {
        pedidos.confirmarEntrega(referencia);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/consulta/{referencia}")
    public ResponseEntity<PedidoResponse> consultar(@PathVariable String referencia) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(pedidos.consultar(referencia));
    }
}
