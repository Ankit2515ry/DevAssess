package dev.devassess.activity.infra.mongo;

import java.time.Duration;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/** MongoDB has no Flyway here: the collections appear by themselves, and only indexes must be made. */
@Component
class MongoIndexes implements ApplicationRunner {

    private final MongoTemplate mongo;

    MongoIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        mongo.indexOps(ActivityStore.BUCKETS).createIndex(new Index().on("sessionId", Direction.ASC)
                .on("minute", Direction.ASC).on("part", Direction.ASC).unique());
        // A TTL index: MongoDB deletes each document when the time in expireAt has passed
        for (String collection : new String[] {ActivityStore.BUCKETS, SessionStore.SESSIONS}) {
            mongo.indexOps(collection).createIndex(new Index().on("expireAt", Direction.ASC).expire(Duration.ZERO));
        }
        mongo.indexOps(SessionStore.SESSIONS).createIndex(new Index().on("contestSlug", Direction.ASC)
                .on("_id", Direction.DESC));
    }
}
