package repairdesk.application;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import repairdesk.domain.Ticket;
import repairdesk.domain.TicketStatus;

public class WorkloadReportService {

    private final TicketRepository tickets;
    private final Clock clock;

    public WorkloadReportService(TicketRepository tickets, Clock clock) {
        this.tickets = tickets;
        this.clock = clock;
    }

    public WorkloadReport report() {
        List<Ticket> allTickets = tickets.findAll();
        Instant now = clock.instant();

        Map<TicketStatus, Long> byStatus = allTickets.stream()
                .collect(Collectors.groupingBy(
                        Ticket::status,
                        () -> new EnumMap<>(TicketStatus.class),
                        Collectors.counting()));

        for (TicketStatus status : TicketStatus.values()) {
            byStatus.putIfAbsent(status, 0L);
        }

        long overdueCount = allTickets.stream()
                .filter(ticket -> ticket.isOverdue(now))
                .count();

        return new WorkloadReport(byStatus, overdueCount);
    }
}
