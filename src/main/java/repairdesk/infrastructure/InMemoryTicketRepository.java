package repairdesk.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.UnaryOperator;

import org.springframework.stereotype.Repository;

import repairdesk.application.TicketRepository;
import repairdesk.domain.Ticket;

@Repository
public class InMemoryTicketRepository implements TicketRepository {

    private final ConcurrentMap<UUID, Ticket> tickets = new ConcurrentHashMap<>();

    @Override
    public void save(Ticket ticket) {
        tickets.put(ticket.id(), ticket);
    }

    @Override
    public Optional<Ticket> findById(UUID id) {
        return Optional.ofNullable(tickets.get(id));
    }

    @Override
    public List<Ticket> findAll() {
        return List.copyOf(tickets.values());
    }

    @Override
    public Optional<Ticket> update(UUID id, UnaryOperator<Ticket> change) {
        return Optional.ofNullable(tickets.computeIfPresent(id, (key, current) -> change.apply(current)));
    }
}
