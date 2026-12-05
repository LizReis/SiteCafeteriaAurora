package br.com.cafeaurora.dto;

import br.com.cafeaurora.enums.TipoAtendimento;

/** Dados fixos, sem vínculo com uma pessoa ou endereço real. */
public final class DadosDemonstracao {
    private DadosDemonstracao() {}
    public static final String NOME = "Cliente demonstrativo";
    public static final String TELEFONE = "00000000000";
    public static final String EMAIL = "cliente@example.invalid";
    public static final EnderecoRequest ENDERECO =
        new EnderecoRequest("00000000", "Rua Demonstrativa", "0", null, "Bairro Fictício");

    public static PedidoRequest normalizar(PedidoRequest pedido) {
        return new PedidoRequest(NOME, TELEFONE, EMAIL, pedido.tipoAtendimento(),
            pedido.formaPagamento(), pedido.tipoAtendimento() == TipoAtendimento.ENTREGA ? ENDERECO : null,
            null, pedido.itens(), pedido.cotacao(), pedido.trocoPara());
    }
}
