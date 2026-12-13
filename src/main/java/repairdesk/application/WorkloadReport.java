package repairdesk.application;

import java.util.Map;

import repairdesk.domain.TicketStatus;

public record WorkloadReport(Map<TicketStatus, Long> byStatus, long overdueCount) {
}
