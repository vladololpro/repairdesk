package repairdesk.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class SlaPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(SlaConfiguration.class);

    @Test
    void validDurationsAreBound() {
        contextRunner
                .withPropertyValues("repair.sla.normal=48h", "repair.sla.urgent=8h")
                .run(context -> {
                    assertThat(context.getStartupFailure()).isNull();
                    SlaProperties properties = context.getBean(SlaProperties.class);
                    assertThat(properties.normal()).isEqualTo(Duration.ofHours(48));
                    assertThat(properties.urgent()).isEqualTo(Duration.ofHours(8));
                });
    }

    @Test
    void missingDurationStopsStartup() {
        contextRunner
                .withPropertyValues("repair.sla.normal=48h")
                .run(context -> assertThat(context.getStartupFailure()).isNotNull());
    }

    @Test
    void urgentDurationMustBeShorterThanNormal() {
        contextRunner
                .withPropertyValues("repair.sla.normal=8h", "repair.sla.urgent=8h")
                .run(context -> assertThat(context.getStartupFailure()).isNotNull());

        contextRunner
                .withPropertyValues("repair.sla.normal=4h", "repair.sla.urgent=8h")
                .run(context -> assertThat(context.getStartupFailure()).isNotNull());
    }

    @Test
    void durationsMustBePositive() {
        assertThatThrownBy(() -> new SlaProperties(Duration.ZERO, Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
        assertThatThrownBy(() -> new SlaProperties(Duration.ofHours(1), Duration.ofHours(-1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SlaProperties.class)
    static class SlaConfiguration {
    }
}
