package repairdesk.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class TicketTest {

    private static final Instant NOW = Instant.parse("2026-01-10T09:00:00Z");
    private static final Duration NORMAL_SLA = Duration.ofHours(48);
    private static final Duration URGENT_SLA = Duration.ofHours(8);

    @Test
    void normalTicketGetsNormalDeadline() {
        Ticket ticket = Ticket.receive("Laptop", "Does not start", null, NOW, NORMAL_SLA, URGENT_SLA);

        assertThat(ticket.priority()).isEqualTo(TicketPriority.NORMAL);
        assertThat(ticket.status()).isEqualTo(TicketStatus.RECEIVED);
        assertThat(ticket.receivedAt()).isEqualTo(NOW);
        assertThat(ticket.repairDeadline()).isEqualTo(NOW.plus(NORMAL_SLA));
    }

    @Test
    void urgentTicketGetsUrgentDeadline() {
        Ticket ticket = Ticket.receive("Phone", "Broken screen", TicketPriority.URGENT, NOW, NORMAL_SLA, URGENT_SLA);

        assertThat(ticket.priority()).isEqualTo(TicketPriority.URGENT);
        assertThat(ticket.repairDeadline()).isEqualTo(NOW.plus(URGENT_SLA));
    }

    @Test
    void requiredTextFieldsAreValidated() {
        assertThatThrownBy(() -> Ticket.receive("  ", "Issue", null, NOW, NORMAL_SLA, URGENT_SLA))
                .isInstanceOf(InvalidTicketDataException.class)
                .hasMessageContaining("deviceName");
        assertThatThrownBy(() -> Ticket.receive("Laptop", null, null, NOW, NORMAL_SLA, URGENT_SLA))
                .isInstanceOf(InvalidTicketDataException.class)
                .hasMessageContaining("issueDescription");
    }

    @Test
    void ticketIsOverdueOnlyAfterDeadlineAndOnlyForActiveStatuses() {
        Ticket received = Ticket.receive("Laptop", "Issue", null, NOW, NORMAL_SLA, URGENT_SLA);

        assertThat(received.isOverdue(received.repairDeadline())).isFalse();
        assertThat(received.isOverdue(received.repairDeadline().plusNanos(1))).isTrue();

        Ticket ready = received
                .assignTo(UUID.randomUUID())
                .complete("Fixed");
        assertThat(ready.isOverdue(ready.repairDeadline().plusSeconds(60))).isFalse();

        Ticket issued = ready.issue();
        assertThat(issued.isOverdue(issued.repairDeadline().plusSeconds(60))).isFalse();
    }

    @Test
    void fullLifecycleKeepsTechnicianAndResolution() {
        UUID technicianId = UUID.randomUUID();
        Ticket ticket = Ticket.receive("Laptop", "Issue", TicketPriority.URGENT, NOW, NORMAL_SLA, URGENT_SLA);

        Ticket assigned = ticket.assignTo(technicianId);
        assertThat(assigned.status()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(assigned.technicianId()).isEqualTo(technicianId);

        Ticket ready = assigned.complete("  Replaced the battery  ");
        assertThat(ready.status()).isEqualTo(TicketStatus.READY);
        assertThat(ready.technicianId()).isEqualTo(technicianId);
        assertThat(ready.resolution()).isEqualTo("Replaced the battery");

        Ticket issued = ready.issue();
        assertThat(issued.status()).isEqualTo(TicketStatus.ISSUED);
        assertThat(issued.technicianId()).isEqualTo(technicianId);
        assertThat(issued.resolution()).isEqualTo("Replaced the battery");
    }

    @Test
    void forbiddenTransitionsAreRejected() {
        Ticket received = Ticket.receive("Laptop", "Issue", null, NOW, NORMAL_SLA, URGENT_SLA);

        assertThatThrownBy(() -> received.complete("Fixed"))
                .isInstanceOf(InvalidTransitionException.class);
        assertThatThrownBy(() -> received.issue())
                .isInstanceOf(InvalidTransitionException.class);
        assertThatThrownBy(() -> received.assignTo(null))
                .isInstanceOf(InvalidTicketDataException.class);
    }

    @Test
    void transitionTableIsExplicit() {
        Ticket received = Ticket.receive("Laptop", "Issue", null, NOW, NORMAL_SLA, URGENT_SLA);
        assertThat(received.canTransitionTo(TicketStatus.IN_PROGRESS)).isTrue();
        assertThat(received.canTransitionTo(TicketStatus.RECEIVED)).isFalse();

        Ticket inProgress = received.assignTo(UUID.randomUUID());
        assertThat(inProgress.canTransitionTo(TicketStatus.READY)).isTrue();
        assertThat(inProgress.canTransitionTo(TicketStatus.RECEIVED)).isFalse();

        Ticket ready = inProgress.complete("Fixed");
        assertThat(ready.canTransitionTo(TicketStatus.ISSUED)).isTrue();
        assertThat(ready.canTransitionTo(TicketStatus.IN_PROGRESS)).isFalse();

        Ticket issued = ready.issue();
        assertThat(issued.canTransitionTo(TicketStatus.ISSUED)).isFalse();
    }
}
