package repairdesk.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import repairdesk.application.TechnicianService;
import repairdesk.domain.Technician;
import repairdesk.web.dto.TechnicianResponse;

@RestController
@RequestMapping("/technicians")
public class TechnicianController {

    private final TechnicianService technicianService;

    public TechnicianController(TechnicianService technicianService) {
        this.technicianService = technicianService;
    }

    @GetMapping
    public List<TechnicianResponse> list() {
        return technicianService.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    private TechnicianResponse toResponse(Technician technician) {
        return new TechnicianResponse(technician.id(), technician.name());
    }
}
