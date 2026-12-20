package dev.devassess.submission.infra.messaging;

import dev.devassess.platform.events.GradingCompletedV1;
import dev.devassess.platform.events.GradingFailedV1;
import dev.devassess.platform.events.GradingStartedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.kafka.EventReader;
import dev.devassess.platform.outbox.ProcessedEvents;
import dev.devassess.submission.app.GradingService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class GradingResultsListener {

    private final EventReader reader;
    private final ProcessedEvents processed;
    private final GradingService grading;

    GradingResultsListener(EventReader reader, ProcessedEvents processed, GradingService grading) {
        this.reader = reader;
        this.processed = processed;
        this.grading = grading;
    }

    @KafkaListener(topics = Topics.GRADING_RESULTS)
    @Transactional
    void on(String message) {
        var event = reader.read(message);
        if (!processed.firstTime(event.eventId())) {
            return;
        }
        switch (event.type()) {
            case "GradingStarted" -> grading.started(reader.data(event, GradingStartedV1.class));
            case "GradingCompleted" -> grading.completed(reader.data(event, GradingCompletedV1.class));
            case "GradingFailed" -> grading.failed(reader.data(event, GradingFailedV1.class));
            default -> { }   // not for us
        }
    }
}
