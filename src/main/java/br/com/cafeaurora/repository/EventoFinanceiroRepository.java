package br.com.cafeaurora.repository;

import br.com.cafeaurora.model.EventoFinanceiro;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventoFinanceiroRepository extends JpaRepository<EventoFinanceiro, Long> {
    List<EventoFinanceiro> findByPedidoIdOrderByOcorridoEmAscIdAsc(Long pedido);
}
