package repairdesk.web.dto;

import java.time.Instant;
import java.util.UUID;

import repairdesk.domain.TicketPriority;
import repairdesk.domain.TicketStatus;

public record TicketResponse(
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
}
