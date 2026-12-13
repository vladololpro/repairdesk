package repairdesk.web;

import org.springframework.stereotype.Component;

import repairdesk.domain.Ticket;
import repairdesk.web.dto.TicketResponse;

@Component
public class TicketMapper {

    public TicketResponse toResponse(Ticket ticket) {
        return new TicketResponse(
                ticket.id(),
                ticket.deviceName(),
                ticket.issueDescription(),
                ticket.priority(),
                ticket.status(),
                ticket.receivedAt(),
                ticket.repairDeadline(),
                ticket.technicianId(),
                ticket.resolution());
    }
}
