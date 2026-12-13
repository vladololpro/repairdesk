package repairdesk.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "repair.report")
public record ReportProperties(String directory) {

    public ReportProperties {
        if (directory == null || directory.isBlank()) {
            throw new IllegalArgumentException("repair.report.directory must be set");
        }
    }
}
