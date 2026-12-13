package repairdesk.domain;

import java.util.Objects;
import java.util.UUID;

public record Technician(UUID id, String name) {

    public Technician {
        Objects.requireNonNull(id, "id is required");
        if (name == null || name.isBlank()) {
            throw new InvalidTicketDataException("technician name must not be blank");
        }
        name = name.trim();
    }
}
