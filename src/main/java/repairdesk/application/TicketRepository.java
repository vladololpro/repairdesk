package repairdesk.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import repairdesk.domain.Ticket;

public interface TicketRepository {

    void save(Ticket ticket);

    Optional<Ticket> findById(UUID id);

    List<Ticket> findAll();

    Optional<Ticket> update(UUID id, UnaryOperator<Ticket> change);
}
