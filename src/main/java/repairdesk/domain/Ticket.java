package repairdesk.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Ticket(
        UUID id,
        String deviceName,
        String issueDescription,
        TicketPriority priority,
        TicketStatus status,
        Instant receivedAt,
        Instant repairDeadline,
        UUID technicianId,
        String resolution
) {

    public static Ticket receive(
            String deviceName,
            String issueDescription,
            TicketPriority priority,
            Instant receivedAt,
            Duration normalSla,
            Duration urgentSla
    ) {
        requireText(deviceName, "deviceName");
        requireText(issueDescription, "issueDescription");
        Objects.requireNonNull(receivedAt, "receivedAt is required");
        Objects.requireNonNull(normalSla, "normal SLA is required");
        Objects.requireNonNull(urgentSla, "urgent SLA is required");

        TicketPriority effectivePriority = priority == null ? TicketPriority.NORMAL : priority;
        Duration sla = effectivePriority == TicketPriority.URGENT ? urgentSla : normalSla;

        return new Ticket(
                UUID.randomUUID(),
                deviceName.trim(),
                issueDescription.trim(),
                effectivePriority,
                TicketStatus.RECEIVED,
                receivedAt,
                receivedAt.plus(sla),
                null,
                null
        );
    }

    public Ticket assignTo(UUID technicianId) {
        requireTransitionTo(TicketStatus.IN_PROGRESS);
        if (technicianId == null) {
            throw new InvalidTicketDataException("technicianId is required for assignment");
        }
        return new Ticket(id, deviceName, issueDescription, priority, TicketStatus.IN_PROGRESS,
                receivedAt, repairDeadline, technicianId, resolution);
    }

    public Ticket complete(String resolution) {
        requireTransitionTo(TicketStatus.READY);
        requireText(resolution, "resolution");
        return new Ticket(id, deviceName, issueDescription, priority, TicketStatus.READY,
                receivedAt, repairDeadline, technicianId, resolution.trim());
    }

    public Ticket issue() {
        requireTransitionTo(TicketStatus.ISSUED);
        return new Ticket(id, deviceName, issueDescription, priority, TicketStatus.ISSUED,
                receivedAt, repairDeadline, technicianId, resolution);
    }

    public boolean canTransitionTo(TicketStatus targetStatus) {
        return switch (status) {
            case RECEIVED -> targetStatus == TicketStatus.IN_PROGRESS;
            case IN_PROGRESS -> targetStatus == TicketStatus.READY;
            case READY -> targetStatus == TicketStatus.ISSUED;
            case ISSUED -> false;
        };
    }

    public boolean isOverdue(Instant now) {
        return (status == TicketStatus.RECEIVED || status == TicketStatus.IN_PROGRESS)
                && now.isAfter(repairDeadline);
    }

    private void requireTransitionTo(TicketStatus targetStatus) {
        if (!canTransitionTo(targetStatus)) {
            throw new InvalidTransitionException(
                    "Ticket " + id + " cannot move from " + status + " to " + targetStatus);
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidTicketDataException(field + " must not be blank");
        }
    }
}
