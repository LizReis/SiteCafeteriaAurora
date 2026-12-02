package br.com.cafeaurora.pagamento;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class PixConfigTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(PixConfig.class);

    @Test void modoSeguroPorPadrao() {
        runner.run(context -> assertThat(context.getBean(PixConfig.Opcoes.class).demonstracao()).isFalse());
    }

    @Test void permiteDemonstracaoEmDesenvolvimento() {
        runner.withPropertyValues("spring.profiles.active=dev", "cafe.pix.modo=DEMONSTRACAO")
            .run(context -> assertThat(context.getBean(PixConfig.Opcoes.class).demonstracao()).isTrue());
    }

    @Test void recusaDemonstracaoEmProducaoMesmoComDevAtivo() {
        runner.withPropertyValues("spring.profiles.active=dev,prod", "cafe.pix.modo=DEMONSTRACAO")
            .run(context -> assertThat(context.getStartupFailure()).hasRootCauseMessage(
                "Pix demonstrativo exige perfis exclusivamente dev ou test"));
    }
}
