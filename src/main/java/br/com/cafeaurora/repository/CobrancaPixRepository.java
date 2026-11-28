package br.com.cafeaurora.repository;

import br.com.cafeaurora.model.CobrancaPix;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CobrancaPixRepository extends JpaRepository<CobrancaPix, Long> {
    Optional<CobrancaPix> findFirstByPedidoIdOrderByTentativaDesc(Long pedido);
    List<CobrancaPix> findByPedidoIdOrderByTentativaDesc(Long pedido);

    @Query("""
        select c.pedidoAtivo from CobrancaPix c
        where c.pedidoAtivo is not null and (c.expiraEm <= :agora
            or (:aprovar = true and c.aprovarApos <= :agora))
        order by c.id
        """)
    List<Long> buscarVencidas(Instant agora, boolean aprovar, Pageable pagina);
}
