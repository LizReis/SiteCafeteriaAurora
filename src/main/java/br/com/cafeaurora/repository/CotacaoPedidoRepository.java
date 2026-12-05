package br.com.cafeaurora.repository;
import br.com.cafeaurora.model.CotacaoPedido;
import org.springframework.data.jpa.repository.JpaRepository;
public interface CotacaoPedidoRepository extends JpaRepository<CotacaoPedido,String> {
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("delete from CotacaoPedido c where c.expiraEm < :limite")
    int removerExpiradasAntesDe(@org.springframework.data.repository.query.Param("limite") java.time.Instant limite);
}
