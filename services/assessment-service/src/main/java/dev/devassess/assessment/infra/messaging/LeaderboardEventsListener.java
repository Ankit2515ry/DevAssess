package dev.devassess.assessment.infra.messaging;

import dev.devassess.assessment.app.ContestService;
import dev.devassess.platform.events.ContestFinalizedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.kafka.EventReader;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** The final ranking ends a contest. */
@Component
class LeaderboardEventsListener {

    private final EventReader reader;
    private final ContestService contests;

    LeaderboardEventsListener(EventReader reader, ContestService contests) {
        this.reader = reader;
        this.contests = contests;
    }

    /** Handling an event twice changes nothing: the UPDATE checks the old status. */
    @KafkaListener(topics = Topics.LEADERBOARD_EVENTS)
    void on(String message) {
        var event = reader.read(message);
        if (event.type().equals("ContestFinalized")) {
            contests.finalized(reader.data(event, ContestFinalizedV1.class).contestId());
        }
    }
}
