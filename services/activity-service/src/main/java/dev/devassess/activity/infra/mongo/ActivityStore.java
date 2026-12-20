package dev.devassess.activity.infra.mongo;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import dev.devassess.platform.events.ActivityRecordedV1.Event;
import dev.devassess.platform.events.ActivityRecordedV1.Op;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

/**
 * The "bucket pattern" (design 05 §3): one document holds all events of one minute of a session.
 * Reading an hour needs 60 documents instead of thousands, and one write stores a whole batch.
 */
@Repository
public class ActivityStore {

    static final String BUCKETS = "activity_buckets";
    private static final int MAX_EVENTS = 500;
    /** A document of MongoDB can have 16 MB. Long before that, the minute continues in another part. */
    private static final int MAX_BYTES = 3 * 1024 * 1024;

    /** @param next the cursor for the next page, or null */
    public record Page(List<Event> events, String next) {
    }

    private final MongoTemplate mongo;

    ActivityStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /**
     * Stores a batch in one step, so it is there completely or not at all. The bucket remembers the
     * ids of its batches: Kafka can deliver a batch twice, and it must be stored once.
     */
    public void add(UUID sessionId, UUID batchId, List<Event> events, Instant expireAt) {
        Date minute = Date.from(events.getFirst().at().truncatedTo(ChronoUnit.MINUTES));
        Criteria sameMinute = where("sessionId").is(sessionId).and("minute").is(minute);
        Query newest = Query.query(sameMinute).with(Sort.by(Sort.Direction.DESC, "part"));
        newest.fields().include("part", "count", "bytes", "batches");
        List<Document> parts = mongo.find(newest, Document.class, BUCKETS);
        if (parts.stream().anyMatch(p -> p.getList("batches", UUID.class).contains(batchId))) {
            return;
        }
        int bytes = events.stream().mapToInt(ActivityStore::size).sum();
        Document last = parts.isEmpty() ? null : parts.getFirst();
        int part = last == null ? 0 : last.getInteger("part");
        if (last != null && (last.getInteger("count") + events.size() > MAX_EVENTS
                || last.getInteger("bytes") + bytes > MAX_BYTES)) {
            part++;
        }
        try {
            mongo.upsert(Query.query(where("sessionId").is(sessionId).and("minute").is(minute).and("part").is(part)
                            .and("batches").ne(batchId)),
                    new Update().push("events").each(events.stream().map(ActivityStore::document).toArray())
                            .push("batches", batchId).inc("count", events.size()).inc("bytes", bytes)
                            .setOnInsert("expireAt", Date.from(expireAt)), BUCKETS);
        } catch (DuplicateKeyException e) {
            // Another instance wrote to the same minute at the same moment. The listener tries again.
            throw new IllegalStateException("Two writers for session " + sessionId, e);
        }
    }

    /** @param after the cursor of the page before, or null. @param buckets how many minutes at most */
    public Page page(UUID sessionId, String after, int buckets) {
        Criteria criteria = where("sessionId").is(sessionId);
        if (after != null) {
            String[] position = after.split("\\.");
            Date minute = new Date(Long.parseLong(position[0]));
            criteria = new Criteria().andOperator(criteria, new Criteria().orOperator(
                    where("minute").gt(minute),
                    where("minute").is(minute).and("part").gt(Integer.parseInt(position[1]))));
        }
        List<Document> found = mongo.find(Query.query(criteria).with(Sort.by("minute", "part")).limit(buckets + 1),
                Document.class, BUCKETS);
        boolean more = found.size() > buckets;
        List<Document> page = more ? found.subList(0, buckets) : found;
        List<Event> events = new ArrayList<>();
        page.forEach(bucket -> bucket.getList("events", Document.class).forEach(e -> events.add(event(e))));
        // The editor and the terminal send separately. The sort keeps the order of equal times.
        events.sort(Comparator.comparing(Event::at));
        Document last = page.isEmpty() ? null : page.getLast();
        return new Page(events, more ? last.getDate("minute").getTime() + "." + last.getInteger("part") : null);
    }

    public List<Event> all(UUID sessionId) {
        return page(sessionId, null, 100_000).events();
    }

    private static int size(Event event) {
        int size = 60 + (event.text() == null ? 0 : event.text().length());
        if (event.ops() != null) {
            size += event.ops().stream().mapToInt(op -> 30 + op.text().length()).sum();
        }
        return size;
    }

    /** Only the fields that have a value: most events are short, and there are many of them. */
    private static Document document(Event event) {
        Document document = new Document("t", Date.from(event.at())).append("type", event.type());
        if (event.path() != null) {
            document.append("file", event.path());
        }
        if (event.text() != null) {
            document.append("text", event.text());
        }
        if (event.ops() != null) {
            document.append("ops", event.ops().stream().map(op -> new Document("from", op.from())
                    .append("len", op.len()).append("text", op.text())).toList());
        }
        if (event.pasted()) {
            document.append("pasted", true);
        }
        if (event.data() != null && !event.data().isEmpty()) {
            document.append("data", new Document(Map.copyOf(event.data())));
        }
        return document;
    }

    private static Event event(Document d) {
        List<Document> ops = d.getList("ops", Document.class);
        Map<String, String> data = new HashMap<>();
        if (d.get("data") instanceof Document values) {
            values.forEach((key, value) -> data.put(key, String.valueOf(value)));
        }
        return new Event(d.getDate("t").toInstant(), d.getString("type"), d.getString("file"), d.getString("text"),
                ops == null ? null : ops.stream().map(op -> new Op(op.getInteger("from"), op.getInteger("len"),
                        op.getString("text"))).toList(), d.getBoolean("pasted", false), data.isEmpty() ? null : data);
    }
}
