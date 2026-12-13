package repairdesk.infrastructure.csv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import repairdesk.application.ReportExportException;
import repairdesk.infrastructure.config.ReportProperties;

class ReportPublisherTest {

    @TempDir
    private Path temporaryDirectory;

    @Test
    void publishesNewReportAtomically() throws IOException {
        ReportPublisher publisher = publisherFor(temporaryDirectory);

        Path published = publisher.publish("report.csv", "new content".getBytes(StandardCharsets.UTF_8));

        assertThat(published).isEqualTo(temporaryDirectory.resolve("report.csv"));
        assertThat(Files.readString(published, StandardCharsets.UTF_8)).isEqualTo("new content");
        try (var files = Files.list(temporaryDirectory)) {
            assertThat(files.filter(path -> path.getFileName().toString().endsWith(".tmp"))).isEmpty();
        }
    }

    @Test
    void replacesPreviouslyPublishedReport() throws IOException {
        Path target = temporaryDirectory.resolve("report.csv");
        Files.writeString(target, "old content", StandardCharsets.UTF_8);
        ReportPublisher publisher = publisherFor(temporaryDirectory);

        publisher.publish("report.csv", "fresh content".getBytes(StandardCharsets.UTF_8));

        assertThat(Files.readString(target, StandardCharsets.UTF_8)).isEqualTo("fresh content");
    }

    @Test
    void failedUpdateKeepsPreviouslyPublishedReport() throws IOException {
        Assumptions.assumeTrue(
                FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "POSIX file permissions are required for this test");
        Assumptions.assumeFalse("root".equals(System.getProperty("user.name")),
                "Permission checks do not apply to root");

        Path target = temporaryDirectory.resolve("report.csv");
        Files.writeString(target, "previous report", StandardCharsets.UTF_8);
        Set<PosixFilePermission> originalPermissions = Files.getPosixFilePermissions(temporaryDirectory);
        ReportPublisher publisher = publisherFor(temporaryDirectory);

        try {
            Files.setPosixFilePermissions(temporaryDirectory, PosixFilePermissions.fromString("r-x------"));

            assertThatThrownBy(() -> publisher.publish("report.csv", "broken content".getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(ReportExportException.class);

            assertThat(Files.readString(target, StandardCharsets.UTF_8)).isEqualTo("previous report");
        } finally {
            Files.setPosixFilePermissions(temporaryDirectory, originalPermissions);
        }
    }

    private ReportPublisher publisherFor(Path directory) {
        return new ReportPublisher(new ReportProperties(directory.toString()));
    }
}
