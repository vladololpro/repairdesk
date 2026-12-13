package repairdesk.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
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
                "repair.report.directory=target/test-reports-technicians"
        })
class TechnicianWebTest {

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
    void listsTechniciansForAssignment() throws Exception {
        Technician technician = new Technician(UUID.randomUUID(), "Listed Technician");
        technicians.save(technician);

        HttpResponse<String> response = api.get("/technicians");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = api.json(response);
        assertThat(body.isArray()).isTrue();
        assertThat(body.valueStream()
                .anyMatch(node -> node.get("id").asText().equals(technician.id().toString())))
                .isTrue();
    }
}
