package repairdesk.domain;

public class InvalidTicketDataException extends RuntimeException {

    public InvalidTicketDataException(String message) {
        super(message);
    }
}
