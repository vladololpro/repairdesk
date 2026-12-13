package repairdesk.web.dto;

import java.util.UUID;

import repairdesk.domain.TicketStatus;

import jakarta.validation.constraints.NotNull;

public record ChangeStatusRequest(
        @NotNull(message = "status is required")
        TicketStatus status,

        UUID technicianId,

        String resolution
) {
}
