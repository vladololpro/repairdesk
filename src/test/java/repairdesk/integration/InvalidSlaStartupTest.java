package repairdesk.integration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import repairdesk.RepairDeskApplication;

class InvalidSlaStartupTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(RepairDeskApplication.class)
            .withPropertyValues(
                    "repair.demo.enabled=false",
                    "repair.report.directory=target/test-reports-invalid-sla");

    @Test
    void invalidDurationsStopApplicationStartup() {
        contextRunner
                .withPropertyValues("repair.sla.normal=8h", "repair.sla.urgent=8h")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasStackTraceContaining("repair.sla.urgent must be less than repair.sla.normal"));
    }
}
