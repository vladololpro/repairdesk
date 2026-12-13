package repairdesk.web.dto;

import repairdesk.domain.TicketPriority;

import jakarta.validation.constraints.NotBlank;

public record CreateTicketRequest(
        @NotBlank(message = "deviceName must not be blank")
        String deviceName,

        @NotBlank(message = "issueDescription must not be blank")
        String issueDescription,

        TicketPriority priority
) {
}
