package repairdesk.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import repairdesk.domain.Ticket;
import repairdesk.domain.TicketPriority;
import repairdesk.domain.TicketStatus;
import repairdesk.support.FakeTicketRepository;

class WorkloadReportServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-01T10:00:00Z");
    private static final Duration NORMAL_SLA = Duration.ofHours(48);
    private static final Duration URGENT_SLA = Duration.ofHours(8);

    private FakeTicketRepository tickets;
    private WorkloadReportService service;

    @BeforeEach
    void setUp() {
        tickets = new FakeTicketRepository();
        service = new WorkloadReportService(tickets, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void reportContainsAllStatusesEvenWhenThereAreNoTickets() {
        WorkloadReport report = service.report();

        assertThat(report.byStatus()).containsKeys(TicketStatus.values());
        assertThat(report.byStatus().values()).containsOnly(0L);
        assertThat(report.overdueCount()).isZero();
    }

    @Test
    void reportCountsStatusesAndOnlyActiveOverdueTickets() {
        Ticket overdueReceived = Ticket.receive("Overdue received", "Issue", TicketPriority.NORMAL,
                NOW.minus(Duration.ofHours(49)), NORMAL_SLA, URGENT_SLA);
        Ticket activeInProgress = Ticket.receive("In progress", "Issue", TicketPriority.NORMAL,
                NOW, NORMAL_SLA, URGENT_SLA).assignTo(UUID.randomUUID());
        Ticket overdueButReady = Ticket.receive("Ready", "Issue", TicketPriority.URGENT,
                NOW.minus(Duration.ofHours(10)), NORMAL_SLA, URGENT_SLA)
                .assignTo(UUID.randomUUID())
                .complete("Fixed");
        Ticket issued = Ticket.receive("Issued", "Issue", TicketPriority.NORMAL,
                NOW.minus(Duration.ofHours(49)), NORMAL_SLA, URGENT_SLA)
                .assignTo(UUID.randomUUID())
                .complete("Fixed")
                .issue();

        tickets.save(overdueReceived);
        tickets.save(activeInProgress);
        tickets.save(overdueButReady);
        tickets.save(issued);

        WorkloadReport report = service.report();

        assertThat(report.byStatus().get(TicketStatus.RECEIVED)).isEqualTo(1L);
        assertThat(report.byStatus().get(TicketStatus.IN_PROGRESS)).isEqualTo(1L);
        assertThat(report.byStatus().get(TicketStatus.READY)).isEqualTo(1L);
        assertThat(report.byStatus().get(TicketStatus.ISSUED)).isEqualTo(1L);
        assertThat(report.overdueCount()).isEqualTo(1L);
        assertThat(report.byStatus().keySet())
                .containsExactly(TicketStatus.RECEIVED, TicketStatus.IN_PROGRESS, TicketStatus.READY, TicketStatus.ISSUED);
    }
}
