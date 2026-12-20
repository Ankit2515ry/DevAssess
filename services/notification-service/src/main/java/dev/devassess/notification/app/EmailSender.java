package dev.devassess.notification.app;

import dev.devassess.notification.domain.Notification;
import dev.devassess.notification.infra.persistence.NotificationStore;
import dev.devassess.notification.infra.persistence.NotificationStore.Email;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends the emails. The list of open emails is in the database, so nothing is lost if the mail server
 * or this service stops. An email can arrive twice if we crash exactly between sending it and writing
 * that down: SMTP has no transaction that includes our database.
 */
@Component
public class EmailSender {

    private static final Logger log = LoggerFactory.getLogger(EmailSender.class);
    private static final int MAX_ATTEMPTS = 6;

    record Text(String subject, String body, String path) {
    }

    private final NotificationStore notifications;
    private final JavaMailSender mail;
    private final String from;
    private final String publicUrl;

    EmailSender(NotificationStore notifications, JavaMailSender mail, @Value("${devassess.mail-from}") String from,
            @Value("${devassess.public-url}") String publicUrl) {
        this.notifications = notifications;
        this.mail = mail;
        this.from = from;
        this.publicUrl = publicUrl;
    }

    @Scheduled(fixedDelay = 2_000)
    public void sendDue() {
        List<Email> due;
        do {
            due = notifications.takeDue(20, Duration.ofMinutes(2));
            due.forEach(this::send);
        } while (!due.isEmpty());
    }

    private void send(Email email) {
        Notification n = email.notification();
        Text text = text(n);
        if (email.email() == null || text == null) {
            notifications.emailFinished(n.id(), "NONE");
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email.email());
        // A line break in a subject could add headers to the email
        message.setSubject(text.subject().replaceAll("\\p{Cntrl}+", " "));
        message.setText("""
                Hello %s,

                %s

                %s%s

                You can switch off these emails in DevAssess, behind the bell.
                """.formatted(email.name(), text.body(), publicUrl, text.path()));
        try {
            mail.send(message);
            notifications.emailFinished(n.id(), "SENT");
        } catch (MailException e) {
            if (email.attempt() >= MAX_ATTEMPTS) {
                log.error("Email for notification {} cannot be sent: {}", n.id(), e.toString());
                notifications.emailFinished(n.id(), "FAILED");
            } else {
                Duration pause = Duration.ofSeconds(10L << email.attempt());   // 20 s, 40 s, ... about 10 min in all
                log.warn("Email for notification {} failed, trying again in {}: {}", n.id(), pause, e.toString());
                notifications.emailAgainIn(n.id(), pause);
            }
        }
    }

    private static String before(String value) {
        return value == null || value.isEmpty() ? "" : " (before: " + value + ")";
    }

    /** @return null for types that have no email */
    static Text text(Notification n) {
        String title = n.data().getOrDefault("contestTitle", "");
        String contest = "/contests/" + n.data().getOrDefault("contestSlug", "");
        return switch (n.type()) {
            case Notification.RESULT_READY -> new Text("Your result is ready",
                    "your submission is graded: " + n.data().get("score") + " of " + n.data().get("maxScore")
                            + " points.", "/sessions/" + n.data().get("sessionId"));
            case Notification.CONTEST_STARTING -> {
                long minutes = Math.max(1, Math.ceilDiv(Duration.between(Instant.now(),
                        Instant.parse(n.data().get("startsAt"))).toSeconds(), 60L));
                yield new Text(title + " starts in " + minutes + (minutes == 1 ? " minute" : " minutes"),
                        "the contest \"" + title + "\" starts soon. You are registered.", contest);
            }
            case Notification.CONTEST_CANCELLED -> new Text(title + " is cancelled",
                    "the contest \"" + title + "\" will not take place.", contest);
            case Notification.CONTEST_RESULT -> new Text("Final ranking of " + title,
                    "you reached place " + n.data().get("rank") + " of " + n.data().get("participants") + " with "
                            + n.data().get("points") + " points.", contest);
            case Notification.RESULT_CHANGED -> new Text("Your result has changed",
                    "we corrected a test and graded your submission again: " + n.data().get("score") + " of "
                            + n.data().get("maxScore") + " points" + before(n.data().get("scoreBefore")) + ".",
                    "/sessions/" + n.data().get("sessionId"));
            case Notification.CONTEST_RESULT_CHANGED -> new Text("The ranking of " + title + " has changed",
                    "we corrected a test and graded submissions again. You are now in place " + n.data().get("rank")
                            + " of " + n.data().get("participants") + before(n.data().get("rankBefore")) + ", with "
                            + n.data().get("points") + " points.", contest);
            default -> null;
        };
    }
}
