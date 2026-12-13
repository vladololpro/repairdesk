package repairdesk.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import repairdesk.application.PublishedReport;
import repairdesk.application.ReportExporter;
import repairdesk.application.WorkloadReport;
import repairdesk.application.WorkloadReportService;
import repairdesk.web.dto.ExportReportResponse;
import repairdesk.web.dto.WorkloadReportResponse;

@RestController
@RequestMapping("/reports")
public class ReportController {

    private final WorkloadReportService reportService;
    private final ReportExporter reportExporter;

    public ReportController(WorkloadReportService reportService, ReportExporter reportExporter) {
        this.reportService = reportService;
        this.reportExporter = reportExporter;
    }

    @GetMapping("/workload")
    public WorkloadReportResponse workload() {
        WorkloadReport report = reportService.report();
        return new WorkloadReportResponse(report.byStatus(), report.overdueCount());
    }

    @PostMapping("/workload/export")
    public ExportReportResponse export() {
        PublishedReport published = reportExporter.export();
        return new ExportReportResponse(published.file().toString(), published.publishedAt());
    }
}
