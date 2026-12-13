package repairdesk.infrastructure.demo;

import java.util.UUID;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import repairdesk.application.TechnicianRepository;
import repairdesk.application.TicketService;
import repairdesk.domain.Technician;
import repairdesk.domain.Ticket;
import repairdesk.domain.TicketPriority;
import repairdesk.domain.TicketStatus;

@Configuration
public class DemoDataConfig {

    @Bean
    @ConditionalOnProperty(name = "repair.demo.enabled", havingValue = "true", matchIfMissing = true)
    public ApplicationRunner demoDataInitializer(TechnicianRepository technicians, TicketService ticketService) {
        return args -> {
            Technician petrov = new Technician(UUID.randomUUID(), "Петров Иван");
            Technician sokolov = new Technician(UUID.randomUUID(), "Соколов Михаил");
            technicians.save(petrov);
            technicians.save(sokolov);

            ticketService.create("MacBook Pro 14", "Does not turn on", TicketPriority.URGENT);

            Ticket inProgress = ticketService.create("Dell XPS 13", "Battery drains quickly", TicketPriority.NORMAL);
            ticketService.changeStatus(inProgress.id(), TicketStatus.IN_PROGRESS, petrov.id(), null);

            Ticket ready = ticketService.create("iPhone 15", "Cracked screen", TicketPriority.URGENT);
            ticketService.changeStatus(ready.id(), TicketStatus.IN_PROGRESS, sokolov.id(), null);
            ticketService.changeStatus(ready.id(), TicketStatus.READY, null, "Replaced screen and tested touch");

            Ticket issued = ticketService.create("HP LaserJet Pro", "Paper jam", TicketPriority.NORMAL);
            ticketService.changeStatus(issued.id(), TicketStatus.IN_PROGRESS, petrov.id(), null);
            ticketService.changeStatus(issued.id(), TicketStatus.READY, null, "Cleaned rollers");
            ticketService.changeStatus(issued.id(), TicketStatus.ISSUED, null, null);
        };
    }
}
