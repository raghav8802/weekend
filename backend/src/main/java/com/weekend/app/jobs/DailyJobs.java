package com.weekend.app.jobs;

import com.weekend.app.booking.BookingMessages;
import com.weekend.app.booking.BookingRepository;
import com.weekend.app.lead.LeadService;
import com.weekend.app.notify.Message;
import com.weekend.app.notify.Notifier;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Morning reminders: guests and hosts the day before a stay, hosts 7 days before their plan ends.
 * Safe on several servers: each message has a fixed dedupe key, so it is queued once.
 */
@Component
public class DailyJobs {

    private static final Logger log = LoggerFactory.getLogger(DailyJobs.class);
    static final int PLAN_WARNING_DAYS = 7;

    private final BookingRepository bookings;
    private final PropertyRepository properties;
    private final BookingMessages bookingMessages;
    private final Notifier notifier;
    private final Environment env;

    public DailyJobs(BookingRepository bookings, PropertyRepository properties, BookingMessages bookingMessages,
                     Notifier notifier, Environment env) {
        this.bookings = bookings;
        this.properties = properties;
        this.bookingMessages = bookingMessages;
        this.notifier = notifier;
        this.env = env;
    }

    @Scheduled(cron = "0 0 10 * * *", zone = "Asia/Kolkata")
    public void morning() {
        if (env.getProperty("app.jobs.enabled", Boolean.class, true)) {
            sendReminders(LocalDate.now(LeadService.INDIA));
        }
    }

    public void sendReminders(LocalDate today) {
        int stays = 0;
        for (var b : bookings.confirmedStartingOn(today.plusDays(1))) {
            properties.findById(b.propertyId()).ifPresent(p -> bookingMessages.reminders(b, p));
            stays++;
        }
        LocalDate lastDay = today.plusDays(PLAN_WARNING_DAYS);
        int plans = 0;
        for (Property p : properties.planEndingOn(lastDay)) {
            notifier.send(Message.PLAN_ENDING_HOST, p.hostPhone(), "plan-ending:" + p.id() + ":" + lastDay, p.demo(),
                    p.hostFirstName(), p.name(),
                    lastDay.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)),
                    notifier.link("/host"));
            plans++;
        }
        log.info("Daily reminders queued: {} stays, {} plans ending", stays, plans);
    }
}
