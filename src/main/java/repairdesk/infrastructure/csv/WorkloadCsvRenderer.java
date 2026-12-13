package repairdesk.infrastructure.csv;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.stereotype.Component;

import repairdesk.application.ReportExportException;
import repairdesk.application.WorkloadReport;
import repairdesk.domain.TicketStatus;

@Component
public class WorkloadCsvRenderer {

    public byte[] render(WorkloadReport report) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (Writer writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
             CSVPrinter printer = new CSVPrinter(writer, CSVFormat.DEFAULT.builder()
                     .setHeader("status", "count")
                     .setRecordSeparator("\n")
                     .get())) {

            for (TicketStatus status : TicketStatus.values()) {
                printer.printRecord(status.name(), report.byStatus().getOrDefault(status, 0L));
            }
            printer.printRecord("OVERDUE", report.overdueCount());
        } catch (IOException exception) {
            throw new ReportExportException("Failed to render workload report as CSV", exception);
        }
        return output.toByteArray();
    }
}
