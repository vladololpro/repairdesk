package repairdesk.infrastructure.csv;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import repairdesk.application.WorkloadReport;
import repairdesk.domain.TicketStatus;

class WorkloadCsvRendererTest {

    private final WorkloadCsvRenderer renderer = new WorkloadCsvRenderer();

    @Test
    void rendersHeaderAllStatusesAndOverdueRow() {
        Map<TicketStatus, Long> byStatus = new LinkedHashMap<>();
        byStatus.put(TicketStatus.RECEIVED, 2L);
        byStatus.put(TicketStatus.IN_PROGRESS, 1L);
        byStatus.put(TicketStatus.READY, 0L);
        byStatus.put(TicketStatus.ISSUED, 3L);

        byte[] csv = renderer.render(new WorkloadReport(byStatus, 1));

        assertThat(new String(csv, StandardCharsets.UTF_8)).isEqualTo("""
                status,count
                RECEIVED,2
                IN_PROGRESS,1
                READY,0
                ISSUED,3
                OVERDUE,1
                """);
    }
}
