package dev.devassess.grader;

import dev.devassess.platform.events.EventEnvelope;
import dev.devassess.platform.events.GradingCompletedV1;
import dev.devassess.platform.events.GradingFailedV1;
import dev.devassess.platform.events.GradingJobRequestedV1;
import dev.devassess.platform.events.GradingStartedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.kafka.EventReader;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.AcknowledgeType;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Takes jobs from the queue (design 04 §11.2). The job is confirmed only after its result is in
 * Kafka. If this process dies before that, the job comes back; submission-service ignores a second
 * result for the same attempt.
 */
@Component
class GradingJobListener {

    static final String ID = "grading-jobs";
    static final String GROUP = "graders";

    private static final Logger log = LoggerFactory.getLogger(GradingJobListener.class);

    private final JobRunner runner;
    private final EventReader reader;
    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final String host;

    GradingJobListener(JobRunner runner, EventReader reader, KafkaTemplate<String, String> kafka, JsonMapper json,
            GraderProperties grader) {
        this.runner = runner;
        this.reader = reader;
        this.kafka = kafka;
        this.json = json;
        this.host = grader.host();
    }

    /**
     * {@link ShareGroup} starts it. A normal return confirms the job. After an exception,
     * {@link #afterError} decides.
     */
    @KafkaListener(id = ID, topics = Topics.GRADING_JOBS, groupId = GROUP, containerFactory = "gradingJobs",
            autoStartup = "false")
    void on(ConsumerRecord<String, String> record) throws Exception {
        GradingJobRequestedV1 job;
        try {
            var event = reader.read(record.value());
            if (!event.type().equals("GradingJobRequested")) {
                return;   // from a newer version of submission-service
            }
            job = reader.data(event, GradingJobRequestedV1.class);
        } catch (JacksonException | NullPointerException e) {
            log.error("A job cannot be read, so it is thrown away: {}", e.toString());
            return;
        }
        log.info("Job {}, attempt {}, {} (delivery {})", job.submissionId(), job.attempt(), job.challengeSlug(),
                record.deliveryCount().orElse((short) 1));
        publish(job.submissionId(), grade(job));
    }

    /** The result could not be sent. Give the job back instead of losing it. */
    static AcknowledgeType afterError(ConsumerRecord<?, ?> record, Exception e) {
        log.error("Job {} goes back into the queue", record.key(), e);
        return AcknowledgeType.RELEASE;
    }

    /** A failure of our platform is a result too: submission-service decides when to try again. */
    private Record grade(GradingJobRequestedV1 job) {
        try {
            GradingCompletedV1 result = runner.run(job, phase -> started(job, phase));
            log.info("Job {}: {} {}", job.submissionId(), result.outcome(), result.phases());
            return result;
        } catch (Exception e) {
            log.error("Job {} failed on our side", job.submissionId(), e);
            String reason = e.toString();
            return new GradingFailedV1(job.submissionId(), job.attempt(),
                    reason.substring(0, Math.min(500, reason.length())), host);
        }
    }

    /** Only for the progress in the browser, so a problem here must not stop the job. */
    private void started(GradingJobRequestedV1 job, String phase) {
        try {
            publish(job.submissionId(), new GradingStartedV1(job.submissionId(), job.attempt(), phase, host));
        } catch (Exception e) {
            log.warn("Could not report the progress of job {}: {}", job.submissionId(), e.toString());
        }
    }

    /** Waits until Kafka has stored it. There is no outbox, because there is no database. */
    private void publish(UUID submission, Record data) throws Exception {
        String type = data.getClass().getSimpleName().replaceFirst("V1$", "");
        kafka.send(Topics.GRADING_RESULTS, submission.toString(), json.writeValueAsString(new EventEnvelope<>(
                UuidV7.create(), type, 1, Instant.now(), "grader-worker", "submission", submission, data)))
                .get(15, TimeUnit.SECONDS);
    }
}
