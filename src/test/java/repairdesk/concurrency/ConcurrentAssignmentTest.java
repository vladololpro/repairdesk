package repairdesk.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
                "repair.report.directory=target/test-reports-concurrency"
        })
class ConcurrentAssignmentTest {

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
    void onlyOneConcurrentAssignmentWins() throws Exception {
        Technician anna = new Technician(UUID.randomUUID(), "Anna");
        Technician mikhail = new Technician(UUID.randomUUID(), "Mikhail");
        technicians.save(anna);
        technicians.save(mikhail);

        HttpResponse<String> created = api.post("/tickets",
                Map.of("deviceName", "Laptop", "issueDescription", "Concurrent test"));
        assertThat(created.statusCode()).isEqualTo(201);
        UUID ticketId = UUID.fromString(api.json(created).get("id").asText());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Callable<HttpResponse<String>> assignAnna = assignment(ticketId, anna.id(), ready, start);
            Callable<HttpResponse<String>> assignMikhail = assignment(ticketId, mikhail.id(), ready, start);

            Future<HttpResponse<String>> annaResult = executor.submit(assignAnna);
            Future<HttpResponse<String>> mikhailResult = executor.submit(assignMikhail);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            HttpResponse<String> first = annaResult.get(10, TimeUnit.SECONDS);
            HttpResponse<String> second = mikhailResult.get(10, TimeUnit.SECONDS);

            List<Integer> statuses = List.of(first.statusCode(), second.statusCode()).stream().sorted().toList();
            assertThat(statuses).containsExactly(200, 409);

            HttpResponse<String> loser = first.statusCode() == 409 ? first : second;
            assertThat(api.json(loser).get("code").asText()).isEqualTo("INVALID_TRANSITION");

            UUID winningTechnician = first.statusCode() == 200 ? anna.id() : mikhail.id();
            JsonNode stored = api.json(api.get("/tickets/" + ticketId));
            assertThat(stored.get("status").asText()).isEqualTo("IN_PROGRESS");
            assertThat(stored.get("technicianId").asText()).isEqualTo(winningTechnician.toString());
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(Duration.ofSeconds(5).toMillis(), TimeUnit.MILLISECONDS)).isTrue();
        }
    }

    private Callable<HttpResponse<String>> assignment(
            UUID ticketId,
            UUID technicianId,
            CountDownLatch ready,
            CountDownLatch start
    ) {
        return () -> {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent start was not released");
            }
            return api.patch("/tickets/" + ticketId + "/status",
                    Map.of("status", "IN_PROGRESS", "technicianId", technicianId.toString()));
        };
    }
}
