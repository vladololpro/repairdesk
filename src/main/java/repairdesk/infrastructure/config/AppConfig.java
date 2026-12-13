package repairdesk.infrastructure.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import repairdesk.application.TechnicianRepository;
import repairdesk.application.TechnicianService;
import repairdesk.application.TicketRepository;
import repairdesk.application.TicketService;
import repairdesk.application.WorkloadReportService;

@Configuration
public class AppConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public TicketService ticketService(
            TicketRepository ticketRepository,
            TechnicianRepository technicianRepository,
            Clock clock,
            SlaProperties slaProperties
    ) {
        return new TicketService(
                ticketRepository,
                technicianRepository,
                clock,
                slaProperties.normal(),
                slaProperties.urgent());
    }

    @Bean
    public WorkloadReportService workloadReportService(TicketRepository ticketRepository, Clock clock) {
        return new WorkloadReportService(ticketRepository, clock);
    }

    @Bean
    public TechnicianService technicianService(TechnicianRepository technicianRepository) {
        return new TechnicianService(technicianRepository);
    }
}
