package repairdesk.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import repairdesk.application.TicketService;
import repairdesk.domain.Ticket;
import repairdesk.domain.TicketPriority;
import repairdesk.domain.TicketStatus;
import repairdesk.web.dto.ChangeStatusRequest;
import repairdesk.web.dto.CreateTicketRequest;
import repairdesk.web.dto.TicketResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/tickets")
public class TicketController {

    private final TicketService ticketService;
    private final TicketMapper ticketMapper;

    public TicketController(TicketService ticketService, TicketMapper ticketMapper) {
        this.ticketService = ticketService;
        this.ticketMapper = ticketMapper;
    }

    @PostMapping
    public ResponseEntity<TicketResponse> create(@Valid @RequestBody CreateTicketRequest request) {
        Ticket ticket = ticketService.create(
                request.deviceName(), request.issueDescription(), request.priority());
        return ResponseEntity
                .created(URI.create("/tickets/" + ticket.id()))
                .body(ticketMapper.toResponse(ticket));
    }

    @GetMapping("/{id}")
    public TicketResponse get(@PathVariable UUID id) {
        return ticketMapper.toResponse(ticketService.find(id));
    }

    @GetMapping
    public List<TicketResponse> list(
            @RequestParam(required = false) TicketStatus status,
            @RequestParam(required = false) TicketPriority priority
    ) {
        return ticketService.search(status, priority).stream()
                .map(ticketMapper::toResponse)
                .toList();
    }

    @PatchMapping("/{id}/status")
    public TicketResponse changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody ChangeStatusRequest request
    ) {
        Ticket ticket = ticketService.changeStatus(
                id, request.status(), request.technicianId(), request.resolution());
        return ticketMapper.toResponse(ticket);
    }
}
