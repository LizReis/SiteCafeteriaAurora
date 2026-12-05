package br.com.cafeaurora.controller;

import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

/** Sinaliza prontidão somente após os runners de inicialização, sem sondar o banco. */
@RestController
@Profile("demo")
public class HealthController {
    private final ApplicationAvailability availability;
    public HealthController(ApplicationAvailability availability) {
        this.availability = availability;
    }

    @GetMapping("/healthz")
    public ResponseEntity<Map<String, String>> health() {
        boolean ready = availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC;
        return ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
            .cacheControl(CacheControl.noStore())
            .body(Map.of("status", ready ? "UP" : "STARTING"));
    }
}
