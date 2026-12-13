package repairdesk.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import repairdesk.domain.InvalidTransitionException;
import repairdesk.domain.Technician;
import repairdesk.domain.Ticket;
import repairdesk.domain.TicketPriority;
import repairdesk.domain.TicketStatus;
import repairdesk.support.FakeTicketRepository;

class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-02-01T12:00:00Z");
    private static final Duration NORMAL_SLA = Duration.ofHours(48);
    private static final Duration URGENT_SLA = Duration.ofHours(8);

    private FakeTicketRepository tickets;
    private FakeTechnicianRepository technicians;
    private TicketService service;
    private Technician anna;

    @BeforeEach
    void setUp() {
        tickets = new FakeTicketRepository();
        technicians = new FakeTechnicianRepository();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new TicketService(tickets, technicians, clock, NORMAL_SLA, URGENT_SLA);
        anna = new Technician(UUID.randomUUID(), "Anna");
        technicians.save(anna);
    }

    @Test
    void createUsesClockAndConfiguredDeadline() {
        Ticket normal = service.create("Laptop", "Issue", null);
        Ticket urgent = service.create("Phone", "Issue", TicketPriority.URGENT);

        assertThat(normal.priority()).isEqualTo(TicketPriority.NORMAL);
        assertThat(normal.receivedAt()).isEqualTo(NOW);
        assertThat(normal.repairDeadline()).isEqualTo(NOW.plus(NORMAL_SLA));
        assertThat(urgent.repairDeadline()).isEqualTo(NOW.plus(URGENT_SLA));
        assertThat(tickets.findAll()).hasSize(2);
    }

    @Test
    void fullLifecycleWorksThroughService() {
        Ticket created = service.create("Laptop", "Issue", null);

        Ticket assigned = service.changeStatus(created.id(), TicketStatus.IN_PROGRESS, anna.id(), null);
        assertThat(assigned.status()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(assigned.technicianId()).isEqualTo(anna.id());

        Ticket ready = service.changeStatus(created.id(), TicketStatus.READY, null, "Fixed");
        assertThat(ready.status()).isEqualTo(TicketStatus.READY);
        assertThat(ready.resolution()).isEqualTo("Fixed");
        assertThat(ready.technicianId()).isEqualTo(anna.id());

        Ticket issued = service.changeStatus(created.id(), TicketStatus.ISSUED, null, null);
        assertThat(issued.status()).isEqualTo(TicketStatus.ISSUED);
        assertThat(service.find(created.id()).status()).isEqualTo(TicketStatus.ISSUED);
    }

    @Test
    void requestIsValidatedBeforeTicketLookup() {
        assertThatThrownBy(() -> service.changeStatus(UUID.randomUUID(), TicketStatus.IN_PROGRESS, null, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("technicianId");

        assertThatThrownBy(() -> service.changeStatus(UUID.randomUUID(), TicketStatus.READY, null, "  "))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("resolution");
    }

    @Test
    void transitionIsCheckedBeforeTechnicianLookup() {
        Ticket created = service.create("Laptop", "Issue", null);
        service.changeStatus(created.id(), TicketStatus.IN_PROGRESS, anna.id(), null);

        assertThatThrownBy(() -> service.changeStatus(
                created.id(), TicketStatus.IN_PROGRESS, UUID.randomUUID(), null))
                .isInstanceOf(InvalidTransitionException.class);
    }

    @Test
    void unknownTechnicianIsReportedAfterTransitionCheck() {
        Ticket created = service.create("Laptop", "Issue", null);

        assertThatThrownBy(() -> service.changeStatus(
                created.id(), TicketStatus.IN_PROGRESS, UUID.randomUUID(), null))
                .isInstanceOf(TechnicianNotFoundException.class);
    }

    @Test
    void searchCombinesFiltersAndSortsByPriorityThenReceiveTime() {
        Ticket normal = Ticket.receive("Normal", "Issue", TicketPriority.NORMAL, NOW.minusSeconds(60),
                NORMAL_SLA, URGENT_SLA);
        Ticket urgentEarlier = Ticket.receive("Urgent earlier", "Issue", TicketPriority.URGENT,
                NOW.minusSeconds(120), NORMAL_SLA, URGENT_SLA);
        Ticket urgentLater = Ticket.receive("Urgent later", "Issue", TicketPriority.URGENT,
                NOW, NORMAL_SLA, URGENT_SLA);
        tickets.save(normal);
        tickets.save(urgentEarlier);
        tickets.save(urgentLater);

        List<Ticket> all = service.search(null, null);
        assertThat(all).extracting(Ticket::deviceName)
                .containsExactly("Urgent earlier", "Urgent later", "Normal");

        List<Ticket> urgentOnly = service.search(TicketStatus.RECEIVED, TicketPriority.URGENT);
        assertThat(urgentOnly).extracting(Ticket::deviceName)
                .containsExactly("Urgent earlier", "Urgent later");

        assertThat(service.search(TicketStatus.IN_PROGRESS, null)).isEmpty();
    }

    @Test
    void searchUsesIdAsFinalTieBreaker() {
        Ticket first = Ticket.receive("First", "Issue", TicketPriority.NORMAL, NOW, NORMAL_SLA, URGENT_SLA);
        Ticket second = Ticket.receive("Second", "Issue", TicketPriority.NORMAL, NOW, NORMAL_SLA, URGENT_SLA);
        tickets.save(first);
        tickets.save(second);

        List<UUID> expectedOrder = List.of(first.id(), second.id()).stream().sorted().toList();
        assertThat(service.search(null, null)).extracting(Ticket::id).containsExactlyElementsOf(expectedOrder);
    }

    private static final class FakeTechnicianRepository implements TechnicianRepository {

        private final Map<UUID, Technician> data = new HashMap<>();

        @Override
        public void save(Technician technician) {
            data.put(technician.id(), technician);
        }

        @Override
        public Optional<Technician> findById(UUID id) {
            return Optional.ofNullable(data.get(id));
        }

        @Override
        public List<Technician> findAll() {
            return List.copyOf(data.values());
        }
    }
}
