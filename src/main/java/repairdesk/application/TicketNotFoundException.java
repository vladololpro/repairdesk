package repairdesk.application;

public class TicketNotFoundException extends RuntimeException {

    public TicketNotFoundException(Object id) {
        super("Ticket not found: " + id);
    }
}
