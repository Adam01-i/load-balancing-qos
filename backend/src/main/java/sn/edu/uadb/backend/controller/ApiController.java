package sn.edu.uadb.backend.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class ApiController {

    private final String instance = System.getenv()
            .getOrDefault("INSTANCE_NAME", "backend-1");

    @GetMapping("/api/hello")
    public Map<String, String> hello() {
        return Map.of(
                "message", "Bonjour depuis notre API",
                "instance", instance
        );
    }

    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of(
                "status", "UP",
                "instance", instance
        );
    }

    @GetMapping("/api/info")
    public Map<String, String> info() {
        return Map.of(
                "application", "Load Balancing QoS",
                "instance", instance
        );
    }

    @GetMapping("/api/slow")
    public Map<String, String> slow() throws InterruptedException {
        Thread.sleep(3000);

        return Map.of(
                "message", "Réponse après 3 secondes",
                "instance", instance
        );
    }
}
