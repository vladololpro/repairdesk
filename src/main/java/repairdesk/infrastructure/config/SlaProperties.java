package repairdesk.infrastructure.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "repair.sla")
public record SlaProperties(Duration normal, Duration urgent) {

    public SlaProperties {
        requirePositive(normal, "repair.sla.normal");
        requirePositive(urgent, "repair.sla.urgent");
        if (urgent.compareTo(normal) >= 0) {
            throw new IllegalArgumentException(
                    "repair.sla.urgent must be less than repair.sla.normal");
        }
    }

    private static void requirePositive(Duration value, String property) {
        if (value == null) {
            throw new IllegalArgumentException(property + " must be set");
        }
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(property + " must be positive");
        }
    }
}
