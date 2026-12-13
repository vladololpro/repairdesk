package repairdesk.support;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import repairdesk.application.TicketRepository;
import repairdesk.domain.Ticket;

public final class FakeTicketRepository implements TicketRepository {

    private final Map<UUID, Ticket> tickets = new HashMap<>();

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
        Ticket current = tickets.get(id);
        if (current == null) {
            return Optional.empty();
        }
        Ticket updated = change.apply(current);
        tickets.put(id, updated);
        return Optional.of(updated);
    }
}
