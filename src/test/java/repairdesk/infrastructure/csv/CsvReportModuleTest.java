package repairdesk.infrastructure.csv;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import repairdesk.infrastructure.config.ReportProperties;
import repairdesk.support.ApiClient;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "repair.demo.enabled=false",
                "repair.report.directory=${java.io.tmpdir}/repairdesk-csv-module-test"
        })
class CsvReportModuleTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ReportProperties reportProperties;

    private ApiClient api;
    private Path reportDirectory;

    @BeforeEach
    void setUp() throws IOException {
        api = new ApiClient(port);
        reportDirectory = Path.of(reportProperties.directory()).toAbsolutePath().normalize();
        restoreDirectoryPermissions();
        deleteRecursively(reportDirectory);
    }

    @AfterEach
    void tearDown() throws IOException {
        restoreDirectoryPermissions();
        deleteRecursively(reportDirectory);
    }

    @Test
    void exportsWorkloadReportAsUtf8Csv() throws Exception {
        HttpResponse<String> created = api.post("/tickets",
                Map.of("deviceName", "CSV device", "issueDescription", "CSV issue"));
        assertThat(created.statusCode()).isEqualTo(201);

        HttpResponse<String> exported = api.post("/reports/workload/export", "");

        assertThat(exported.statusCode()).isEqualTo(200);
        Path expectedFile = reportDirectory.resolve(WorkloadReportExporter.FILE_NAME);
        assertThat(api.json(exported).get("file").asText()).isEqualTo(expectedFile.toString());
        assertThat(api.json(exported).get("publishedAt").isTextual()).isTrue();

        assertThat(expectedFile).exists();
        String csv = Files.readString(expectedFile, StandardCharsets.UTF_8);
        assertThat(csv).startsWith("status,count\n");
        assertThat(csv).contains("RECEIVED,");
        assertThat(csv).contains("IN_PROGRESS,");
        assertThat(csv).contains("READY,");
        assertThat(csv).contains("ISSUED,");
        assertThat(csv).contains("OVERDUE,");
    }

    @Test
    void failedUpdateKeepsPreviouslyPublishedReportAvailable() throws Exception {
        Assumptions.assumeTrue(
                FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "POSIX file permissions are required for this test");
        Assumptions.assumeFalse("root".equals(System.getProperty("user.name")),
                "Permission checks do not apply to root");

        Files.createDirectories(reportDirectory);
        Path target = reportDirectory.resolve(WorkloadReportExporter.FILE_NAME);
        Files.writeString(target, "previous report", StandardCharsets.UTF_8);
        Set<PosixFilePermission> originalPermissions = Files.getPosixFilePermissions(reportDirectory);

        try {
            Files.setPosixFilePermissions(reportDirectory, PosixFilePermissions.fromString("r-x------"));

            HttpResponse<String> exported = api.post("/reports/workload/export", "");

            assertThat(exported.statusCode()).isEqualTo(500);
            assertThat(api.json(exported).get("code").asText()).isEqualTo("REPORT_EXPORT_FAILED");
            assertThat(Files.readString(target, StandardCharsets.UTF_8)).isEqualTo("previous report");
        } finally {
            Files.setPosixFilePermissions(reportDirectory, originalPermissions);
        }
    }

    private void restoreDirectoryPermissions() throws IOException {
        if (Files.isDirectory(reportDirectory)
                && FileSystems.getDefault().supportedFileAttributeViews().contains("posix")
                && !"root".equals(System.getProperty("user.name"))) {
            Files.setPosixFilePermissions(reportDirectory, PosixFilePermissions.fromString("rwx------"));
        }
    }

    private void deleteRecursively(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
