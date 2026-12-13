package repairdesk.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import repairdesk.domain.Technician;

public interface TechnicianRepository {

    void save(Technician technician);

    Optional<Technician> findById(UUID id);

    List<Technician> findAll();
}
