package repairdesk.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import repairdesk.domain.InvalidTransitionException;
import repairdesk.domain.Ticket;
import repairdesk.domain.TicketPriority;
import repairdesk.domain.TicketStatus;

public class TicketService {

    private static final Comparator<Ticket> QUEUE_ORDER = Comparator
            .comparingInt((Ticket ticket) -> ticket.priority() == TicketPriority.URGENT ? 0 : 1)
            .thenComparing(Ticket::receivedAt)
            .thenComparing(Ticket::id);

    private final TicketRepository tickets;
    private final TechnicianRepository technicians;
    private final Clock clock;
    private final Duration normalSla;
    private final Duration urgentSla;

    public TicketService(
            TicketRepository tickets,
            TechnicianRepository technicians,
            Clock clock,
            Duration normalSla,
            Duration urgentSla
    ) {
        this.tickets = tickets;
        this.technicians = technicians;
        this.clock = clock;
        this.normalSla = normalSla;
        this.urgentSla = urgentSla;
    }

    public Ticket create(String deviceName, String issueDescription, TicketPriority priority) {
        Instant receivedAt = clock.instant();
        Ticket ticket = Ticket.receive(deviceName, issueDescription, priority, receivedAt, normalSla, urgentSla);
        tickets.save(ticket);
        return ticket;
    }

    public Ticket find(UUID id) {
        return tickets.findById(id).orElseThrow(() -> new TicketNotFoundException(id));
    }

    public List<Ticket> search(TicketStatus status, TicketPriority priority) {
        return tickets.findAll().stream()
                .filter(ticket -> status == null || ticket.status() == status)
                .filter(ticket -> priority == null || ticket.priority() == priority)
                .sorted(QUEUE_ORDER)
                .toList();
    }

    public Ticket changeStatus(UUID id, TicketStatus targetStatus, UUID technicianId, String resolution) {
        validateStatusChangeRequest(targetStatus, technicianId, resolution);

        Ticket ticket = find(id);
        if (!ticket.canTransitionTo(targetStatus)) {
            throw new InvalidTransitionException(
                    "Ticket " + id + " cannot move from " + ticket.status() + " to " + targetStatus);
        }
        if (targetStatus == TicketStatus.IN_PROGRESS && technicians.findById(technicianId).isEmpty()) {
            throw new TechnicianNotFoundException(technicianId);
        }

        return tickets.update(id, current -> switch (targetStatus) {
            case IN_PROGRESS -> current.assignTo(technicianId);
            case READY -> current.complete(resolution);
            case ISSUED -> current.issue();
            case RECEIVED -> throw new InvalidTransitionException(
                    "Ticket " + id + " cannot move back to " + targetStatus);
        }).orElseThrow(() -> new TicketNotFoundException(id));
    }

    private void validateStatusChangeRequest(TicketStatus targetStatus, UUID technicianId, String resolution) {
        if (targetStatus == null) {
            throw new InvalidRequestException("status is required");
        }
        if (targetStatus == TicketStatus.IN_PROGRESS && technicianId == null) {
            throw new InvalidRequestException("technicianId is required when status is IN_PROGRESS");
        }
        if (targetStatus == TicketStatus.READY && (resolution == null || resolution.isBlank())) {
            throw new InvalidRequestException("resolution is required when status is READY");
        }
    }
}
