package repairdesk.web.dto;

import java.time.Instant;

public record ExportReportResponse(String file, Instant publishedAt) {
}
