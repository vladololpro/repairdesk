package repairdesk.web.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import repairdesk.application.InvalidRequestException;
import repairdesk.application.ReportExportException;
import repairdesk.application.TechnicianNotFoundException;
import repairdesk.application.TicketNotFoundException;
import repairdesk.domain.InvalidTicketDataException;
import repairdesk.domain.InvalidTransitionException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(TicketNotFoundException.class)
    public ProblemDetail handleTicketNotFound(TicketNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "TICKET_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(TechnicianNotFoundException.class)
    public ProblemDetail handleTechnicianNotFound(TechnicianNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "TECHNICIAN_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(InvalidTransitionException.class)
    public ProblemDetail handleInvalidTransition(InvalidTransitionException exception) {
        return problem(HttpStatus.CONFLICT, "INVALID_TRANSITION", exception.getMessage());
    }

    @ExceptionHandler({InvalidRequestException.class, InvalidTicketDataException.class})
    public ProblemDetail handleInvalidRequest(RuntimeException exception) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException exception) {
        String detail = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .orElse("Request validation failed");
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", detail);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableMessage(HttpMessageNotReadableException exception) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Malformed JSON request");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "Invalid value for parameter '" + exception.getName() + "'");
    }

    @ExceptionHandler(ReportExportException.class)
    public ProblemDetail handleReportExport(ReportExportException exception) {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "REPORT_EXPORT_FAILED", exception.getMessage());
    }

    private ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code);
        return problem;
    }
}
