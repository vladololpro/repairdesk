package repairdesk.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import repairdesk.application.TechnicianRepository;
import repairdesk.domain.Technician;
import repairdesk.support.ApiClient;

import tools.jackson.databind.JsonNode;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "repair.demo.enabled=false",
                "repair.sla.urgent=4h",
                "repair.report.directory=target/test-reports-integration"
        })
class RepairDeskIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TechnicianRepository technicians;

    private ApiClient api;

    @BeforeEach
    void setUp() {
        api = new ApiClient(port);
    }

    @Test
    void urgentSlaOverrideAppliesToNewTicketsWithoutRebuild() throws Exception {
        HttpResponse<String> urgent = api.post("/tickets",
                Map.of("deviceName", "Phone", "issueDescription", "Screen", "priority", "URGENT"));
        HttpResponse<String> normal = api.post("/tickets",
                Map.of("deviceName", "Laptop", "issueDescription", "Battery", "priority", "NORMAL"));

        assertThat(deadlineOffset(urgent)).isEqualTo(Duration.ofHours(4));
        assertThat(deadlineOffset(normal)).isEqualTo(Duration.ofHours(48));
    }

    @Test
    void fullRequestPathFromControllerToRepository() throws Exception {
        Technician technician = new Technician(UUID.randomUUID(), "Integration Technician");
        technicians.save(technician);

        HttpResponse<String> created = api.post("/tickets",
                Map.of("deviceName", "Tablet", "issueDescription", "No image"));
        assertThat(created.statusCode()).isEqualTo(201);
        UUID id = UUID.fromString(api.json(created).get("id").asText());

        assertThat(api.patch("/tickets/" + id + "/status",
                Map.of("status", "IN_PROGRESS", "technicianId", technician.id().toString()))
                .statusCode()).isEqualTo(200);
        assertThat(api.patch("/tickets/" + id + "/status",
                Map.of("status", "READY", "resolution", "Replaced display cable"))
                .statusCode()).isEqualTo(200);
        assertThat(api.patch("/tickets/" + id + "/status",
                Map.of("status", "ISSUED"))
                .statusCode()).isEqualTo(200);

        HttpResponse<String> fetched = api.get("/tickets/" + id);
        JsonNode body = api.json(fetched);
        assertThat(fetched.statusCode()).isEqualTo(200);
        assertThat(body.get("status").asText()).isEqualTo("ISSUED");
        assertThat(body.get("technicianId").asText()).isEqualTo(technician.id().toString());
        assertThat(body.get("resolution").asText()).isEqualTo("Replaced display cable");
    }

    private Duration deadlineOffset(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode body = api.json(response);
        Instant receivedAt = Instant.parse(body.get("receivedAt").asText());
        Instant deadline = Instant.parse(body.get("repairDeadline").asText());
        return Duration.ofMillis(ChronoUnit.MILLIS.between(receivedAt, deadline));
    }
}
