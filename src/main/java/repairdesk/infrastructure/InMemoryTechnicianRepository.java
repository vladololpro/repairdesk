package repairdesk.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.stereotype.Repository;

import repairdesk.application.TechnicianRepository;
import repairdesk.domain.Technician;

@Repository
public class InMemoryTechnicianRepository implements TechnicianRepository {

    private final ConcurrentMap<UUID, Technician> technicians = new ConcurrentHashMap<>();

    @Override
    public void save(Technician technician) {
        technicians.put(technician.id(), technician);
    }

    @Override
    public Optional<Technician> findById(UUID id) {
        return Optional.ofNullable(technicians.get(id));
    }

    @Override
    public List<Technician> findAll() {
        return List.copyOf(technicians.values());
    }
}
