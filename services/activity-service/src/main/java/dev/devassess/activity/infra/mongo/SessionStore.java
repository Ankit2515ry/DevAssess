package dev.devassess.activity.infra.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import dev.devassess.activity.domain.RecordedSession;
import dev.devassess.platform.events.SessionCreatedV1;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

/** Which sessions are recorded, and the names of people. Copies from the events of other services. */
@Repository
public class SessionStore {

    static final String SESSIONS = "recorded_sessions";
    private static final String PEOPLE = "people";

    private final MongoTemplate mongo;

    SessionStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /** Can be repeated, as can all methods here: an event may arrive twice. */
    public void created(SessionCreatedV1 s, Instant at) {
        mongo.upsert(byId(s.sessionId()), new Update().set("userId", s.userId()).set("mode", s.mode())
                .set("challengeSlug", s.challengeSlug()).set("stackProfile", s.stackProfile())
                .set("contestSlug", s.contestSlug()).set("createdAt", Date.from(at))
                .set("expireAt", Date.from(at.plus(RecordedSession.retention(s.mode())))), SESSIONS);
    }

    /** Does nothing for sessions without a recording. */
    public void started(UUID id, Instant at) {
        mongo.updateFirst(byId(id), new Update().set("startedAt", Date.from(at)), SESSIONS);
    }

    public void ended(UUID id, Instant at) {
        mongo.updateFirst(byId(id).addCriteria(where("endedAt").exists(false)),
                new Update().set("endedAt", Date.from(at)), SESSIONS);
    }

    public Optional<RecordedSession> find(UUID id) {
        return Optional.ofNullable(mongo.findOne(byId(id), Document.class, SESSIONS)).map(SessionStore::session);
    }

    /** Newest first: the ids are made from the time. */
    public List<RecordedSession> page(String contestSlug, UUID before, int size) {
        Criteria criteria = new Criteria();
        if (contestSlug != null) {
            criteria = criteria.and("contestSlug").is(contestSlug);
        }
        if (before != null) {
            criteria = criteria.and("_id").lt(before);
        }
        return mongo.find(Query.query(criteria).with(Sort.by(Sort.Direction.DESC, "_id")).limit(size),
                Document.class, SESSIONS).stream().map(SessionStore::session).toList();
    }

    public void saveName(UUID userId, String name) {
        mongo.upsert(byId(userId), new Update().set("name", name), PEOPLE);
    }

    public Map<UUID, String> names(Collection<UUID> users) {
        Map<UUID, String> names = new HashMap<>();
        mongo.find(Query.query(where("_id").in(users)), Document.class, PEOPLE)
                .forEach(p -> names.put(p.get("_id", UUID.class), p.getString("name")));
        return names;
    }

    private static Query byId(UUID id) {
        return Query.query(where("_id").is(id));
    }

    private static RecordedSession session(Document d) {
        return new RecordedSession(d.get("_id", UUID.class), d.get("userId", UUID.class), d.getString("mode"),
                d.getString("challengeSlug"), d.getString("stackProfile"), d.getString("contestSlug"),
                time(d, "createdAt"), time(d, "startedAt"), time(d, "endedAt"));
    }

    private static Instant time(Document d, String field) {
        return d.getDate(field) == null ? null : d.getDate(field).toInstant();
    }
}
