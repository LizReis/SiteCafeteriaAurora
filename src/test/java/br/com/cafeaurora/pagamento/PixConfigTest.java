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
                "Pix demonstrativo exige dev/test ou demo com postgres"));
    }

    @Test void permitePixNoPerfilDemoComPostgres() {
        runner.withPropertyValues("spring.profiles.active=demo,postgres", "cafe.pix.modo=DEMONSTRACAO")
            .run(context -> assertThat(context.getBean(PixConfig.Opcoes.class).demonstracao()).isTrue());
    }

    @Test void recusaDemoSemPostgres() {
        runner.withPropertyValues("spring.profiles.active=demo")
            .run(context -> assertThat(context.getStartupFailure()).hasRootCauseMessage(
                "O perfil demo exige exclusivamente demo e postgres"));
    }

    @Test void recusaDemoMisturadoComDev() {
        runner.withPropertyValues("spring.profiles.active=demo,postgres,dev", "cafe.pix.modo=DEMONSTRACAO")
            .run(context -> assertThat(context.getStartupFailure()).hasRootCauseMessage(
                "O perfil demo exige exclusivamente demo e postgres"));
    }

    @Test void recusaPixNoPostgresSemDemo() {
        runner.withPropertyValues("spring.profiles.active=postgres", "cafe.pix.modo=DEMONSTRACAO")
            .run(context -> assertThat(context.getStartupFailure()).hasRootCauseMessage(
                "Pix demonstrativo exige dev/test ou demo com postgres"));
    }
}
