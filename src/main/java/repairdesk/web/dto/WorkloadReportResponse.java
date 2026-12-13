package repairdesk.web.dto;

import java.util.Map;

import repairdesk.domain.TicketStatus;

public record WorkloadReportResponse(Map<TicketStatus, Long> byStatus, long overdueCount) {
}
