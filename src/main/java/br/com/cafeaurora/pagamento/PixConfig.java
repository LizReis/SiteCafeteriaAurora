package br.com.cafeaurora.pagamento;

import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(PixConfig.Opcoes.class)
public class PixConfig {
    enum Modo { DESATIVADO, DEMONSTRACAO }

    @ConfigurationProperties("cafe.pix")
    public record Opcoes(Modo modo, Boolean aprovacaoAutomatica, Duration atraso, Duration expiracao,
                         Duration intervalo, Integer maxTentativas) {
        public Opcoes {
            if (modo == null) modo = Modo.DESATIVADO;
            if (aprovacaoAutomatica == null) aprovacaoAutomatica = true;
            if (atraso == null) atraso = Duration.ofSeconds(20);
            if (expiracao == null) expiracao = Duration.ofMinutes(5);
            if (intervalo == null) intervalo = Duration.ofSeconds(30);
            if (maxTentativas == null) maxTentativas = 3;
            if (atraso.isNegative() || !expiracao.isPositive() || !intervalo.isPositive()
                || maxTentativas < 1 || maxTentativas > 20)
                throw new IllegalArgumentException("Prazos ou limite de tentativas Pix inválidos");
        }
        public boolean demonstracao() { return modo == Modo.DEMONSTRACAO; }
    }

    @Bean
    Clock relogioPagamentos(Opcoes opcoes, Environment ambiente) {
        var perfis = Set.of(ambiente.getActiveProfiles());
        boolean demoPublica = perfis.equals(Set.of("demo", "postgres"));
        if (perfis.contains("demo") && !demoPublica)
            throw new IllegalStateException("O perfil demo exige exclusivamente demo e postgres");
        if (opcoes.demonstracao() && !demoPublica
            && (perfis.isEmpty() || !Set.of("dev", "test").containsAll(perfis)))
            throw new IllegalStateException("Pix demonstrativo exige dev/test ou demo com postgres");
        return Clock.systemUTC();
    }
}
