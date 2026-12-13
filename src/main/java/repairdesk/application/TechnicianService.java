package repairdesk.application;

import java.util.Comparator;
import java.util.List;

import repairdesk.domain.Technician;

public class TechnicianService {

    private final TechnicianRepository technicians;

    public TechnicianService(TechnicianRepository technicians) {
        this.technicians = technicians;
    }

    public List<Technician> findAll() {
        return technicians.findAll().stream()
                .sorted(Comparator.comparing(Technician::name).thenComparing(Technician::id))
                .toList();
    }
}
