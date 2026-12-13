package repairdesk.application;

import java.nio.file.Path;
import java.time.Instant;

public record PublishedReport(Path file, Instant publishedAt) {
}
