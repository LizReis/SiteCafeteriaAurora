package br.com.cafeaurora;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@org.springframework.test.context.ActiveProfiles("test")
@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:contexto_test;DB_CLOSE_DELAY=-1")
class CafeAuroraApplicationTests {

    @org.springframework.beans.factory.annotation.Autowired
    org.springframework.context.ApplicationContext contexto;

    @Test
    void contextLoads() {
    }

    @Test
    void exclusaoFisicaDemoNaoExisteNoPerfilH2() {
        org.junit.jupiter.api.Assertions.assertTrue(
            contexto.getBeansOfType(br.com.cafeaurora.service.ExclusaoPedidoDemo.class).isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(contexto.getBeansOfType(br.com.cafeaurora.service.RetencaoPedidosDemo.class).isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(contexto.getBeansOfType(br.com.cafeaurora.service.RetencaoPedidosAgendador.class).isEmpty());
    }
}
