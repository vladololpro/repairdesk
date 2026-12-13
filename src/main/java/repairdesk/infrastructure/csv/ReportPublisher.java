package repairdesk.infrastructure.csv;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.springframework.stereotype.Component;

import repairdesk.application.ReportExportException;
import repairdesk.infrastructure.config.ReportProperties;

@Component
public class ReportPublisher {

    private final ReportProperties properties;

    public ReportPublisher(ReportProperties properties) {
        this.properties = properties;
    }

    public Path publish(String fileName, byte[] content) {
        Path directory = Path.of(properties.directory()).toAbsolutePath().normalize();
        Path temporaryFile = null;

        try {
            Files.createDirectories(directory);
            temporaryFile = Files.createTempFile(directory, fileName + ".", ".tmp");
            Files.write(temporaryFile, content);

            Path target = directory.resolve(fileName);
            try {
                Files.move(temporaryFile, target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                throw new ReportExportException(
                        "The file system does not support atomic move for report publishing", exception);
            }

            temporaryFile = null;
            return target;
        } catch (IOException exception) {
            throw new ReportExportException("Failed to publish report to " + directory, exception);
        } finally {
            if (temporaryFile != null) {
                try {
                    Files.deleteIfExists(temporaryFile);
                } catch (IOException ignored) {
                    // The old report is already safe; the temporary file can be cleaned up later.
                }
            }
        }
    }
}
