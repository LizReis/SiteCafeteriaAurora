package br.com.cafeaurora.dto;
import br.com.cafeaurora.enums.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
public record PedidoRequest(
    @NotBlank @Size(max=120) String nomeCliente,
    @NotBlank @Pattern(regexp="[0-9]{10,11}") String telefoneCliente,
    @NotBlank @Email @Size(max=150) String emailCliente,
    @NotNull TipoAtendimento tipoAtendimento, @NotNull FormaPagamento formaPagamento,
    @Valid EnderecoRequest endereco, @Size(max=500) String observacoes,
    @NotEmpty @Size(max=50) List<@NotNull @Valid ItemPedidoRequest> itens,
    @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String cotacao, java.math.BigDecimal trocoPara) {
    public PedidoRequest(String nomeCliente, String telefoneCliente, String emailCliente,
                         TipoAtendimento tipoAtendimento, FormaPagamento formaPagamento,
                         EnderecoRequest endereco, String observacoes, List<ItemPedidoRequest> itens,
                         String cotacao) {
        this(nomeCliente, telefoneCliente, emailCliente, tipoAtendimento, formaPagamento,
            endereco, observacoes, itens, cotacao, null);
    }

    public String resumoIdempotencia() {
        String resumo = toString();
        // Mantém o fingerprint gravado pelos checkouts anteriores ao campo de troco.
        return trocoPara == null ? resumo.substring(0, resumo.length() - ", trocoPara=null]".length()) + "]" : resumo;
    }

    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejeitarCampo(String nome, Object valor) {
        throw new IllegalArgumentException("Campo não permitido");
    }
}
