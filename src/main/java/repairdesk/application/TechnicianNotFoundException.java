package repairdesk.application;

public class TechnicianNotFoundException extends RuntimeException {

    public TechnicianNotFoundException(Object id) {
        super("Technician not found: " + id);
    }
}
