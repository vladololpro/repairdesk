package repairdesk.infrastructure.csv;

import java.nio.file.Path;
import java.time.Clock;

import org.springframework.stereotype.Component;

import repairdesk.application.PublishedReport;
import repairdesk.application.ReportExporter;
import repairdesk.application.WorkloadReport;
import repairdesk.application.WorkloadReportService;

@Component
public class WorkloadReportExporter implements ReportExporter {

    public static final String FILE_NAME = "workload-report.csv";

    private final WorkloadReportService reportService;
    private final WorkloadCsvRenderer renderer;
    private final ReportPublisher publisher;
    private final Clock clock;

    public WorkloadReportExporter(
            WorkloadReportService reportService,
            WorkloadCsvRenderer renderer,
            ReportPublisher publisher,
            Clock clock
    ) {
        this.reportService = reportService;
        this.renderer = renderer;
        this.publisher = publisher;
        this.clock = clock;
    }

    public PublishedReport export() {
        WorkloadReport report = reportService.report();
        byte[] csv = renderer.render(report);
        Path file = publisher.publish(FILE_NAME, csv);
        return new PublishedReport(file, clock.instant());
    }
}
