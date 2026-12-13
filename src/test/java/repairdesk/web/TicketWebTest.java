package repairdesk.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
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
                "repair.report.directory=target/test-reports-web"
        })
class TicketWebTest {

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
    void createReturns201WithLocationAndDefaults() throws Exception {
        HttpResponse<String> response = api.post("/tickets",
                Map.of("deviceName", "MacBook", "issueDescription", "Does not turn on"));

        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode body = api.json(response);
        assertThat(response.headers().firstValue("Location").orElseThrow())
                .isEqualTo("/tickets/" + body.get("id").asText());
        assertThat(body.get("status").asText()).isEqualTo("RECEIVED");
        assertThat(body.get("priority").asText()).isEqualTo("NORMAL");

        Instant receivedAt = Instant.parse(body.get("receivedAt").asText());
        Instant deadline = Instant.parse(body.get("repairDeadline").asText());
        assertThat(Duration.between(receivedAt, deadline)).isEqualTo(Duration.ofHours(48));

        HttpResponse<String> fetched = api.get("/tickets/" + body.get("id").asText());
        assertThat(fetched.statusCode()).isEqualTo(200);
        assertThat(api.json(fetched).get("id").asText()).isEqualTo(body.get("id").asText());
    }

    @Test
    void successfulStatusChangesReturnUpdatedTicket() throws Exception {
        Technician technician = new Technician(UUID.randomUUID(), "Web Test Technician");
        technicians.save(technician);
        UUID id = createTicket();

        HttpResponse<String> assigned = api.patch("/tickets/" + id + "/status",
                Map.of("status", "IN_PROGRESS", "technicianId", technician.id().toString()));
        assertThat(assigned.statusCode()).isEqualTo(200);
        JsonNode assignedBody = api.json(assigned);
        assertThat(assignedBody.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(assignedBody.get("technicianId").asText()).isEqualTo(technician.id().toString());

        HttpResponse<String> ready = api.patch("/tickets/" + id + "/status",
                Map.of("status", "READY", "resolution", "Replaced battery"));
        assertThat(ready.statusCode()).isEqualTo(200);
        assertThat(api.json(ready).get("resolution").asText()).isEqualTo("Replaced battery");

        HttpResponse<String> issued = api.patch("/tickets/" + id + "/status",
                Map.of("status", "ISSUED"));
        assertThat(issued.statusCode()).isEqualTo(200);
        assertThat(api.json(issued).get("status").asText()).isEqualTo("ISSUED");
    }

    @Test
    void malformedJsonReturns400WithCode() throws Exception {
        HttpResponse<String> response = api.postRaw("/tickets", "{");

        assertProblem(response, 400, "INVALID_REQUEST");
    }

    @Test
    void blankRequiredFieldReturns400WithCode() throws Exception {
        HttpResponse<String> response = api.post("/tickets",
                Map.of("deviceName", "   ", "issueDescription", "Issue"));

        assertProblem(response, 400, "INVALID_REQUEST");
    }

    @Test
    void unknownQueryEnumReturns400WithCode() throws Exception {
        HttpResponse<String> response = api.get("/tickets?status=UNKNOWN");

        assertProblem(response, 400, "INVALID_REQUEST");
    }

    @Test
    void unknownTicketReturns404WithCode() throws Exception {
        HttpResponse<String> response = api.get("/tickets/" + UUID.randomUUID());

        assertProblem(response, 404, "TICKET_NOT_FOUND");
    }

    @Test
    void unknownTechnicianReturns404WithCode() throws Exception {
        UUID id = createTicket();

        HttpResponse<String> response = api.patch("/tickets/" + id + "/status",
                Map.of("status", "IN_PROGRESS", "technicianId", UUID.randomUUID().toString()));

        assertProblem(response, 404, "TECHNICIAN_NOT_FOUND");
    }

    @Test
    void invalidTransitionReturns409WithCode() throws Exception {
        UUID id = createTicket();

        HttpResponse<String> response = api.patch("/tickets/" + id + "/status",
                Map.of("status", "ISSUED"));

        assertProblem(response, 409, "INVALID_TRANSITION");
    }

    @Test
    void missingTechnicianIsRejectedBeforeTicketLookup() throws Exception {
        HttpResponse<String> response = api.patch("/tickets/" + UUID.randomUUID() + "/status",
                Map.of("status", "IN_PROGRESS"));

        assertProblem(response, 400, "INVALID_REQUEST");
    }

    private UUID createTicket() throws Exception {
        HttpResponse<String> response = api.post("/tickets",
                Map.of("deviceName", "Test device", "issueDescription", "Test issue"));
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(api.json(response).get("id").asText());
    }

    private void assertProblem(HttpResponse<String> response, int expectedStatus, String expectedCode) {
        assertThat(response.statusCode()).isEqualTo(expectedStatus);
        JsonNode body = api.json(response);
        assertThat(body.get("code").asText()).isEqualTo(expectedCode);
        assertThat(body.get("status").asInt()).isEqualTo(expectedStatus);
    }
}
