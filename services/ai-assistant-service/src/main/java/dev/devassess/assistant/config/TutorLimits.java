package dev.devassess.assistant.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param silence give up if the model sends nothing for this long; the first answer loads it first
 * @param answer the longest time for one answer
 */
@ConfigurationProperties("devassess.tutor")
public record TutorLimits(int questionsPerSession, int questionsPerMinute, Duration silence, Duration answer) {
}
