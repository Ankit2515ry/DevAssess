# Spring Boot + Kafka

- **Video:** [starts at 54:15:20](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=195320s)
- **Lecturer's code:** [telusko-aliens/kafka-telusko](https://github.com/telusko-aliens/kafka-telusko). The old link `teluskoOrg/kafka-telusko` redirects there. It holds:
  - a **producer** app (port 8081, `POST /kafka/add-course`);
  - a **consumer** app (port 8082, `GET /kafka/get-course`);
  - a diagram image, `Kafka YT telusko.png`.

  Both apps use Spring Boot **3.5.9**, Java 17 and `spring-kafka` (3.3.11, with kafka-clients 3.9.1). The topic is `telusko`.
- **Tested here with:** JDK 25 and **Apache Kafka 4.4.0** (downloaded and SHA-512-checked).
  - The broker ran on Windows in KRaft mode, with no ZooKeeper and no Docker.
  - I ran both lecturer apps, the CLI tools, and my own extended demo (keys, callbacks, concurrency, error handling, dead-letter topic, embedded-Kafka test).
  - I then broke things on purpose: a poison pill, a broker crash, a broker that stayed down.
  - All outputs are real unless marked "expected".

This part follows directly from part 26: microservices that talk **asynchronously** through Kafka instead of calling each other over HTTP.

---

## 1. Why messaging? (the lecturer's starting point)

In part 26, quiz-service called question-service **synchronously** (Feign). When question-service died, quiz-service failed too: 500s, about half of all calls.

The lecturer's diagram compares a monolith with microservices and then introduces **MOM (Message-Oriented Middleware)**:

```
 Producer app ──publish──►  [ Kafka server : Topic ]  ──subscribe──► Consumer app
```

- The producer **doesn't know** who reads the data, or whether anyone is online right now.
- The broker **stores** messages, so a consumer that is down catches up later (shown for real in §11).
- Producers and consumers scale and fail **independently**: this is *temporal decoupling*.

| | Synchronous (REST/Feign) | Asynchronous (Kafka) |
|---|---|---|
| Caller waits? | yes | no, fire the event and continue |
| Receiver must be up? | yes | no, messages wait in the topic |
| Fan-out to many receivers | caller calls each | each consumer group gets a copy |
| Response | immediate | none (or another topic) |
| Good for | queries, "give me X now" | events, "X happened" (order placed, course added) |

Messaging models:
- **Point-to-point (queue):** each message is processed by **one** consumer.
- **Publish/subscribe (topic):** each **subscriber** gets every message.

Kafka does both with **consumer groups** (§3): consumers in one group share the work like a queue, and different groups each get everything, like pub/sub.

---

## 2. What Kafka is

Apache Kafka is a **distributed, partitioned, replicated commit log** used for event streaming.
- It was built at LinkedIn (Jay Kreps, Neha Narkhede, Jun Rao), open-sourced in 2011, and became an Apache top-level project in 2012.
- Messages are **appended** to a log on disk and **kept** for a retention period: `log.retention.hours=168`, i.e. 7 days by default.
- They are **not deleted when read**. Each consumer tracks its own position (offset), so many consumers can read the same data, and can even re-read it.
- Clients **pull** data; the broker doesn't push.

| | Kafka | RabbitMQ (classic broker) |
|---|---|---|
| Model | log; consumers track offsets | queue; broker deletes message after ack |
| Replay old messages | yes (within retention) | no (once acked, gone) |
| Throughput | very high (sequential disk I/O, batching, zero-copy) | high, lower than Kafka at scale |
| Ordering | per partition | per queue |
| Routing | by topic/partition | rich exchanges (direct/topic/fanout/headers) |
| Typical use | event streaming, logs, analytics pipelines, event sourcing | task queues, RPC-style messaging, complex routing |

**C++ analogy:**
- A partition is like an append-only `std::vector<Record>` written to disk.
- A consumer is an **index** into that vector that it moves forward itself.
- Reading doesn't erase anything; another reader just keeps its own index.

---

## 3. Core concepts (the lecturer's list)

| Term | Meaning |
|---|---|
| **Record / message** | key (optional), value, headers, timestamp |
| **Producer** | sends records to a topic; picks the partition (by key hash, or spreads keyless records); doesn't know who reads |
| **Topic** | named category / stream of records, e.g. `telusko` |
| **Partition** | a topic is split into partitions: the unit of **storage, parallelism and ordering**; order is guaranteed **only within a partition** |
| **Offset** | position of a record inside a partition (0, 1, 2…); never reused |
| **Broker** | one Kafka server; stores partitions, serves producers/consumers |
| **Cluster** | several brokers; partitions are spread across them |
| **Replication** | each partition has 1 **leader** and N-1 **followers** on other brokers; **ISR** = in-sync replicas |
| **Consumer** | reads (**pulls**) records from partitions; belongs to a **consumer group** |
| **Consumer group** | consumers sharing a `group.id`; **each partition goes to exactly one consumer of the group** |
| **Committed offset** | per group and partition: "we've processed up to here"; stored in the internal topic `__consumer_offsets` |
| **Lag** | log-end offset minus committed offset = how far behind the group is |

The lecturer's diagram rules for consumer groups:
- **Group 1 has 3 consumers for 3 partitions:** one partition each, maximum parallelism.
- **Group 2 has 4 consumers:** **one sits idle**. More consumers than partitions doesn't help (seen for real in §11).
- **Fewer consumers than partitions:** some consumers read several partitions.
- **Different groups** each get **all** records.

The cluster diagram shows Broker-0/1/2, each holding P1/P2/P3 of the topic. Each partition is the leader on one broker and a replica on the others. If a broker dies, a follower becomes the leader.

---

## 4. ZooKeeper vs KRaft

| | Old Kafka (with ZooKeeper) | Modern Kafka (**KRaft**) |
|---|---|---|
| Metadata (topics, partitions, leaders) | stored in a separate **ZooKeeper** cluster | stored in Kafka itself (`__cluster_metadata` topic) using the Raft protocol |
| Processes to run | ZooKeeper + brokers | brokers (+ controllers, can be the same process) |
| Timeline | until 3.x | KIP-500; preview in **2.8** (2021), production-ready in **3.3** (2022), **ZooKeeper removed in 4.0** (2025) |

The lecturer's slide says "New Kafka (2.8+): No more ZooKeeper dependency". Kafka 4.x **only** supports KRaft.
- Old tutorials start with `zookeeper-server-start.sh`; that script no longer exists in 4.x.
- This broker (4.4.0) ran with `process.roles=broker,controller`: one process does both roles. Its data folder contained `__cluster_metadata-0` and no ZooKeeper.

---

## 5. Installing and running Kafka locally

Kafka is a Java program. Kafka 4.x brokers need **Java 17+**; this run used JDK 25.

**Linux / macOS** ([kafka.apache.org/quickstart](https://kafka.apache.org/quickstart)):
```bash
tar -xzf kafka_2.13-4.4.0.tgz && cd kafka_2.13-4.4.0
KAFKA_CLUSTER_ID="$(bin/kafka-storage.sh random-uuid)"
bin/kafka-storage.sh format --standalone -t $KAFKA_CLUSTER_ID -c config/server.properties
bin/kafka-server-start.sh config/server.properties
```
- `2.13` in the file name is the Scala version the broker was built with; it doesn't matter for Java users.
- **format** runs once; it writes `meta.properties` with the cluster id into `log.dirs`.

**Command Prompt:**
```bat
cd C:\kafka
for /f %i in ('bin\windows\kafka-storage.bat random-uuid') do set KAFKA_CLUSTER_ID=%i
bin\windows\kafka-storage.bat format --standalone -t %KAFKA_CLUSTER_ID% -c config\server.properties
bin\windows\kafka-server-start.bat config\server.properties
```
**PowerShell:**
```powershell
cd C:\kafka
$id = .\bin\windows\kafka-storage.bat random-uuid
.\bin\windows\kafka-storage.bat format --standalone -t $id -c .\config\server.properties
.\bin\windows\kafka-server-start.bat .\config\server.properties
```
**Docker** (expected; Docker isn't installed here):
```bash
docker run -d --name kafka -p 9092:9092 apache/kafka:4.4.0
```

**Native Windows problems hit here (real):**
1. **`The input line is too long.`** The `.bat` scripts build a classpath from every jar's full path. With Kafka unpacked in a deep folder, the command line exceeds the cmd.exe limit. Fixes:
   - unpack to a short path such as `C:\kafka`; or
   - call Java directly, which is what the scripts do anyway:
     ```
     java -cp "libs/*" kafka.Kafka config/server.properties
     java -cp "libs/*" org.apache.kafka.tools.TopicCommand --bootstrap-server localhost:9092 --list
     ```
2. **`log.dirs` default is `/tmp/kraft-combined-logs`**, which on Windows means `C:\tmp\…`. Set your own folder in `config/server.properties`.
3. **Deleting a topic crashed the broker:**
   ```
   ERROR Error while renaming dir for courses.DLT-1 ...
   java.nio.file.AccessDeniedException: ...\courses.DLT-1 -> ...\courses.DLT-1.e053e…-delete
   ERROR Shutdown broker because all log dirs in ... have failed
   ```
   - Kafka renames a deleted partition's folder, but Windows refuses to rename folders with open, memory-mapped files.
   - **Restarting failed the same way**, because on startup it retried the rename.
   - Fix: delete the leftover `courses.DLT-*` folders by hand (the topic was already gone from the metadata), then restart.
   - **Lesson:** native Windows is not a supported production platform for Kafka brokers. Use Docker or WSL for development on Windows.

---

## 6. Command-line tools (real output)

The same tools exist as `bin/*.sh` (Linux) and `bin\windows\*.bat`.

**Create, list and describe topics:**
```
kafka-topics --bootstrap-server localhost:9092 --create --topic demo --partitions 3 --replication-factor 1
Created topic demo.

kafka-topics --bootstrap-server localhost:9092 --describe --topic demo
Topic: demo  PartitionCount: 3  ReplicationFactor: 1  Configs: min.insync.replicas=1,segment.bytes=1073741824
  Topic: demo  Partition: 0  Leader: 1  Replicas: 1  Isr: 1
  Topic: demo  Partition: 1  Leader: 1  Replicas: 1  Isr: 1
  Topic: demo  Partition: 2  Leader: 1  Replicas: 1  Isr: 1

kafka-topics ... --create --topic demo2 --partitions 1 --replication-factor 3
Error ... InvalidReplicationFactorException: Unable to replicate the partition 3 time(s): The target
replication factor of 3 cannot be reached because only 1 broker(s) are registered
```
Replication factor ≤ number of brokers.

**Produce keyed messages and consume from the beginning:**
```
printf 'k1:hello\nk2:world\nk1:again\nk3:three\nk1:fourth\n' | kafka-console-producer --bootstrap-server localhost:9092 --topic demo \
      --reader-property parse.key=true --reader-property key.separator=:

kafka-console-consumer --bootstrap-server localhost:9092 --topic demo --from-beginning \
      --formatter-property print.key=true --formatter-property print.partition=true --formatter-property print.offset=true
Partition:0  Offset:0  k2  world
Partition:1  Offset:0  k3  three
Partition:2  Offset:0  k1  hello
Partition:2  Offset:1  k1  again
Partition:2  Offset:2  k1  fourth
Processed a total of 5 messages
```
- **All three `k1` records went to partition 2, in order** (offsets 0, 1, 2). Same key → same partition → ordered.
- Across partitions there is no global order: `world` (p0) prints before `hello` (p2) although it was sent second.
- In Kafka 4.x, `--property` is deprecated. The tool warned: "Use --reader-property instead" (producer) / "--formatter-property" (consumer).

**Other useful tools:**
```
kafka-get-offsets --bootstrap-server localhost:9092 --topic demo      → demo:0:1  demo:1:1  demo:2:3
kafka-consumer-groups --bootstrap-server localhost:9092 --list
kafka-consumer-groups --bootstrap-server localhost:9092 --describe --group telusko-group [--members]
kafka-topics --bootstrap-server localhost:9092 --alter --topic telusko --partitions 3   # can only INCREASE
```

---

## 7. Keys and partitions

How the producer picks a partition:
1. **Explicit partition** in the record → that one.
2. **Key present** → `murmur2(keyBytes) % numPartitions`. The same key always goes to the same partition, **as long as the partition count doesn't change**.
3. **No key** → the *sticky partitioner* (Kafka 2.4+) fills a batch for one partition, then switches. Six keyless console sends here landed 3 / 2 / 1 on partitions 0 / 1 / 2.

What keys give you:
- **ordering per entity**, e.g. all events for order 42 stay in sequence;
- **co-location** for stateful processing.

A bad key choice leads to **hot partitions**:
- The lecturer sends **every** record with the constant key `"course"`, so all of them go to one partition (§11), whatever the partition count.
- Even good keys hash unevenly with few values. Here 6 course ids gave 5 on p0 and 1 on p2; 30 ids gave **7 / 18 / 5**.

**Adding partitions** changes `hash % n`, so existing keys may move to a new partition and per-key ordering breaks across the change. Choose the partition count up front. Partitions can be increased but **never decreased**.

---

## 8. The lecturer's project: setup and producer

[start.spring.io](https://start.spring.io) dependencies:
- **Spring Web**;
- **Spring for Apache Kafka** (`org.springframework.kafka:spring-kafka`, which brings `spring-kafka-test` for tests);
- Spring Boot DevTools.

Spring Boot auto-configures `KafkaTemplate`, `KafkaAdmin` and the listener container factory from `spring.kafka.*` properties.

`producer/src/main/resources/application.yaml`:
```yaml
server:
  port: 8081
spring:
  application:
    name: producer
  kafka:
    bootstrap-servers: localhost:9092
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.springframework.kafka.support.serializer.JsonSerializer
```
- `bootstrap-servers`: one or more brokers used to **discover** the whole cluster. The default is `localhost:9092`, so the line is optional here.
- Kafka only stores **bytes**, so the producer needs **serializers**:
  - the key (`"course"`) uses `StringSerializer`;
  - the value (`Course`) uses Spring's `JsonSerializer` (Jackson).

```java
public class Course {                       // plain POJO: no-arg constructor + getters/setters (needed by Jackson)
    private String courseId;
    private String title;
    private String trainer;
    private double price;
    // getters, setters, toString
}

@Service
public class KafkaService {
    @Autowired
    private KafkaTemplate<String, Course> kafkaTemplate;     // <key type, value type>

    public String sendMessage(Course course) {
        kafkaTemplate.send("telusko", "course", course);       // topic, key, value
        return "Course message sent to kafka server";
    }
}

@RestController
@RequestMapping("/kafka")
public class KafkaController {
    @Autowired private KafkaService service;

    @PostMapping("/add-course")
    public ResponseEntity<String> addCourse(@RequestBody Course course) {
        return new ResponseEntity<>(service.sendMessage(course), HttpStatus.OK);
    }
}
```
`KafkaTemplate.send(...)` overloads:
- `send(topic, value)`
- `send(topic, key, value)`
- `send(topic, partition, key, value)`
- `send(ProducerRecord)`
- `send(Message<?>)`

Each returns `CompletableFuture<SendResult<K,V>>` (since Spring Kafka 3.0; 2.x returned `ListenableFuture`). The send is **asynchronous**: the record goes into a buffer and a background I/O thread sends batches. The lecturer ignores the future (§12, §13).

---

## 9. The lecturer's consumer

`consumer/src/main/resources/application.yaml`:
```yaml
server:
  port: 8082
spring:
  application:
    name: consumer
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      group-id: telusko-group
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer
      properties:
        spring:
          json:
            trusted:
              packages: com.telusko.kafka.model
```
```java
@Service
public class KafkaService {
    private String message;

    @KafkaListener(topics = "telusko", groupId = "telusko-group")
    public void consume(Course course) {          // value already deserialized into Course
        message = course + " Got the data from kafka";
        System.out.println(message);
    }
    public String getMessage() { return message; }
}

@RestController @RequestMapping("/kafka")
public class KafkaController {
    @Autowired private KafkaService service;
    @GetMapping("/get-course")
    public ResponseEntity<String> getCourse() { return new ResponseEntity<>(service.getMessage(), HttpStatus.OK); }
}
```
- **`@KafkaListener`**: Spring starts a **listener container** with a background thread that polls Kafka and calls the method for each record. You never write the poll loop. The `groupId` in the annotation overrides `spring.kafka.consumer.group-id`.
- **`auto-offset-reset: earliest`**: where to start **when the group has no committed offset yet**. `earliest` means from the beginning; the default `latest` means only new messages. Once offsets are committed, they win (seen in §11).
- **How does `JsonDeserializer` know to build a `Course`?** `JsonSerializer` adds a **type header** to each record. The raw record read with the console consumer:
  ```
  __TypeId__:com.telusko.kafka.model.Course   course   {"courseId":"C101","title":"Spring Boot + Kafka","trainer":"Navin","price":999.0}
  (headers)                                   (key)    (value)
  ```
  - The deserializer instantiates the class named in `__TypeId__`, but **only if its package is trusted**: `spring.json.trusted.packages`. `*` trusts everything; avoid that for untrusted producers.
  - It works here only because **both apps use the same package name** `com.telusko.kafka.model`. In a real system the consumer's class lives elsewhere. Use **type mapping** (§17) or a default type instead.

---

## 10. Running the lecturer's project (real)

```
java -jar producer/target/producer-0.0.1-SNAPSHOT.jar           # 8081, Started in 2.566 s
java -jar consumer/target/producer-0.0.1-SNAPSHOT.jar           # 8082, Started in 2.869 s
```
Both jars are named `producer-…`: the consumer's `pom.xml` was copied without changing `<artifactId>producer</artifactId>`. Its main class is also called `ProducerApplication`.

Consumer log at startup:
```
WARN ... {telusko=UNKNOWN_TOPIC_OR_PARTITION}
INFO ... telusko-group: partitions assigned: [telusko-0]
```
The topic didn't exist yet. The broker **auto-created** it (`auto.create.topics.enable=true` by default) with `num.partitions=1`, so it had **1 partition**.

Calls:
```
GET  :8082/kafka/get-course       → 200, empty body (message is still null)
POST :8081/kafka/add-course {"courseId":"C101","title":"Spring Boot + Kafka","trainer":"Navin","price":999}
     → "Course message sent to kafka server"
consumer console → Course [courseId=C101, title=Spring Boot + Kafka, trainer=Navin, price=999.0] Got the data from kafka
GET  :8082/kafka/get-course       → Course [courseId=C101, ...] Got the data from kafka
```
Requests per shell:

Linux/macOS:
```bash
curl -X POST localhost:8081/kafka/add-course -H "Content-Type: application/json" \
     -d '{"courseId":"C101","title":"Spring Boot + Kafka","trainer":"Navin","price":999}'
curl localhost:8082/kafka/get-course
```
Command Prompt:
```bat
curl -X POST localhost:8081/kafka/add-course -H "Content-Type: application/json" -d "{\"courseId\":\"C101\",\"title\":\"Kafka\",\"trainer\":\"Navin\",\"price\":999}"
```
PowerShell:
```powershell
Invoke-RestMethod -Method Post http://localhost:8081/kafka/add-course -ContentType "application/json" `
  -Body '{"courseId":"C101","title":"Kafka","trainer":"Navin","price":999}'
Invoke-RestMethod http://localhost:8082/kafka/get-course
```

---

## 11. Consumer groups and offsets in action (real experiments)

**a) Offsets and lag.** After the first message:
```
GROUP          TOPIC    PARTITION  CURRENT-OFFSET  LOG-END-OFFSET  LAG
telusko-group  telusko  0          1               1               0
```
**b) Consumer down, messages wait.** I killed the consumer and posted 3 courses (C102–C104):
```
telusko-group  telusko  0          1               4               3      ← lag 3
```
**c) Restart, it catches up.** On restart it printed C102, C103, C104. It **did not** re-read C101: the committed offset (1) wins over `auto-offset-reset: earliest`. `get-course` showed only **C104**, because the field keeps the last message only.

**d) A killed consumer blocks the group for a while.**
- The restarted consumer and a second instance (port 8083) joined, but the group showed "**is rebalancing**".
- The killed member kept partition `telusko-0` until its **session timeout** expired: `session.timeout.ms`, 45 s by default.
- Then: `partitions assigned: [telusko-0]` for one instance and `partitions assigned: []` for the other.
- **One partition means at most one active consumer per group.** The second instance was idle (the lecturer's "c4").

**e) Adding partitions isn't enough.**
- `--alter --partitions 3` worked, but 45 s later both consumers still had the old assignment. Clients only refresh metadata every `metadata.max.age.ms` (5 min).
- Six new courses all went to `telusko-0` anyway (offsets 4→10, partitions 1 and 2 stayed empty), **because every record uses the key `"course"`** (§7).
- Lesson: to scale consumers you need **enough partitions *and* a key that spreads the load**.

**f) Pub/sub across groups.** The console consumers (each in its own auto-generated group `console-consumer-…`) received all records. The lecturer's group was unaffected. Different groups don't compete.

---

## 12. Problems in the lecturer's code

| # | Finding (real) | Why it matters | Fix |
|---|---|---|---|
| 1 | **Poison pill → endless error loop**: one non-JSON record (`this is not json`) at offset 10 made the consumer log `No type information in headers and no default type provided` / `This error handler cannot process 'SerializationException's directly; please consider configuring an 'ErrorHandlingDeserializer'` about **22,000 times per second**. The log reached **2.2 GB** in about 1.5 min; the partition stayed stuck at offset 10 (a new course posted afterwards was never consumed). | one bad record stops the partition and can fill the disk | `ErrorHandlingDeserializer` + dead-letter topic (§15) |
| 2 | Producer says "Course message sent to kafka server" in **3 ms even with the broker down** | the result of `send()` is ignored; failure is silent (§13) | use the future: callback or `.get()` |
| 3 | Constant key `"course"` | everything in one partition; no parallelism, hot partition | key = `courseId` (or no key) |
| 4 | Topic auto-created with 1 partition | can't scale consumers; broker defaults decide | declare a `NewTopic` bean (§13) |
| 5 | `private String message` holds only the last record, no thread safety | `get-course` returns one record (null at start); multi-threaded containers would race | store in a DB / thread-safe structure; a consumer's job is to *process*, not serve the last message |
| 6 | Consumer pom `artifactId producer`, class `ProducerApplication` in the consumer | confusing; both jars named the same | rename |
| 7 | Same `Course` class copied, same package required | `__TypeId__` couples producer and consumer packages | type mapping / shared contract / schema (§17) |
| 8 | `groupId` in both YAML and annotation | duplication (annotation wins) | keep one |
| 9 | Field injection (`@Autowired private`) | harder to test | constructor injection |

---

## 13. A better producer (own demo, real output)

Project `kpro` (Boot 3.5.9, port 8085) holds producer and consumer in one app, for experiments.

**Declare the topic** (`KafkaAdmin` creates it at startup):
```java
@Bean
NewTopic courses() {
    return TopicBuilder.name("courses").partitions(3).replicas(1).build();
}
```
When the topic already existed with fewer partitions, KafkaAdmin increased it, real log:
`Topic 'courses-dlt' exists but has a different partition count: 1 not 3, increasing if the broker supports it`.

**Send with a meaningful key and check the result:**
```java
@PostMapping
public String send(@RequestBody Course course) {
    kafkaTemplate.send("courses", course.courseId(), course)
        .whenComplete((result, ex) -> {
            if (ex != null) System.out.println("SEND FAILED " + course.courseId() + ": " + ex.getMessage());
            else System.out.println("SENT " + course.courseId() + " -> partition "
                    + result.getRecordMetadata().partition() + " offset " + result.getRecordMetadata().offset());
        });
    return "queued " + course.courseId();
}

@PostMapping("/sync")
public Map<String, Object> sendSync(@RequestBody Course course) throws Exception {
    SendResult<String, Course> r = kafkaTemplate.send("courses", course.courseId(), course).get(10, TimeUnit.SECONDS);
    return Map.of("key", course.courseId(), "partition", r.getRecordMetadata().partition(),
                  "offset", r.getRecordMetadata().offset());
}
```
Real:
```
POST /courses/sync A1 → {"key":"A1","offset":0,"partition":0}
... B2,C3,D4,E5 → partition 0;  F6 → {"partition":2,"offset":0}
POST /courses/sync A1 again → {"key":"A1","offset":5,"partition":0}   (same key → same partition)
```
`Course` here is a Java **record**: `record Course(String courseId, String title, String trainer, double price)`. Jackson 2.12+ handles records, so no setters are needed.

**Broker-down experiments (real):**

| Test | Result |
|---|---|
| broker killed, lecturer `POST /kafka/add-course` | **200 "sent" in 0.003 s**; nothing actually sent yet |
| kpro async `POST /courses` | 200 "queued" in 0.005 s |
| kpro `POST /courses/sync` (waits 10 s) | **500** after 10.03 s (`java.util.concurrent.TimeoutException`) |
| broker restarted ~30 s later | **all three were delivered**: DOWN1 (lecturer), DOWN2, and **DOWN3, whose HTTP call had returned 500** |
| broker killed again and left down, async send `LOST` | after 2 minutes the callback printed `SEND FAILED LOST: Failed to send`; cause `TimeoutException: Expiring 1 record(s) for courses-0:120000 ms has passed since batch creation` |

What this teaches:
- **The producer buffers and retries by itself** until `delivery.timeout.ms` (default **120 s**). Short broker outages are invisible.
- After that the record is **dropped**. Only a callback or `get()` tells you. The lecturer's code would never notice.
- **A timeout doesn't mean "not sent".** DOWN3's client got a 500 but the record arrived later. If the client retries, there's a **duplicate**, so consumers should be **idempotent** (§16).
- If metadata for a topic is missing, `send()` itself can block up to `max.block.ms` (60 s).

Producer settings worth knowing (`spring.kafka.producer.*` or `.properties.*`):

| Setting | Default (Kafka 3.0+) | Meaning |
|---|---|---|
| `acks` | `all` | `0` = don't wait, `1` = leader wrote it, `all` = all in-sync replicas wrote it |
| `enable.idempotence` | `true` | broker drops duplicates caused by producer retries (per partition, per session) |
| `retries` | `Integer.MAX_VALUE` | bounded by `delivery.timeout.ms` |
| `delivery.timeout.ms` | 120000 | total time to deliver or fail |
| `linger.ms` / `batch.size` | 5 ms (Kafka 4.0+, earlier 0) / 16 KB | wait a little to send bigger batches (throughput) |
| `compression.type` | none | `lz4`, `zstd`, `snappy`, `gzip` |

---

## 14. A better consumer

```java
@KafkaListener(topics = "courses", groupId = "course-group", concurrency = "3")
public void onCourse(ConsumerRecord<String, Course> rec) {
    Course c = rec.value();
    System.out.printf("RECV key=%s p=%d off=%d thread=%s %s%n",
            rec.key(), rec.partition(), rec.offset(), Thread.currentThread().getName(), c);
    ...
}
```
Real startup and processing:
```
course-group: partitions assigned: [courses-2]
course-group: partitions assigned: [courses-1]
course-group: partitions assigned: [courses-0]
RECV key=A1 p=0 off=0 thread=...KafkaListenerEndpointContainer#1-0-C-1 ...
RECV key=F6 p=2 off=0 thread=...KafkaListenerEndpointContainer#1-2-C-1 ...
```
- **`concurrency = "3"`** gives 3 consumers (threads) in **one** app, the same as 3 instances in the same group. One partition per thread; more than the partition count would be idle.
  - Global setting: `spring.kafka.listener.concurrency=3`.
- Parameters you can declare instead of the plain value:
  - `ConsumerRecord<K,V>` (everything);
  - `@Payload Course c`;
  - `@Header(KafkaHeaders.RECEIVED_PARTITION) int p`;
  - `@Header(KafkaHeaders.OFFSET) long o`;
  - `@Header(KafkaHeaders.RECEIVED_KEY) String key`;
  - `Acknowledgment` (manual ack);
  - `List<Course>` for batch listeners (`spring.kafka.listener.type=batch`).
- Several topics or patterns: `topics = {"a","b"}`, `topicPattern = "orders-.*"`, or specific partitions/offsets via `topicPartitions`.
- The state shared between threads is now a `CopyOnWriteArrayList`, not a plain field.

**Offset commits in Spring Kafka:**
- Spring disables Kafka's `enable.auto.commit` and the **container commits** after your method returns.
- The default `AckMode.BATCH` commits after each poll's records are processed.
- Other modes: `RECORD`; `MANUAL` / `MANUAL_IMMEDIATE`, where you call `ack.acknowledge()`.
- If the app crashes after processing but before the commit, those records are **redelivered**. That's "at least once" (§16).

---

## 15. Error handling: retries and dead-letter topics

**Two kinds of failure:**

| Failure | Where | Default behaviour (Spring Kafka 3.x) |
|---|---|---|
| **Deserialization** (bad bytes, poison pill) | inside `poll()`, before your method | with a plain `JsonDeserializer`: **endless loop** (§12 #1) |
| **Exception in your listener** | your method | `DefaultErrorHandler`: retry 9 more times immediately (10 deliveries), then **log and skip** |

**Fix 1: `ErrorHandlingDeserializer`** wraps the real deserializer. On failure it returns `null` plus a header holding the exception, so the error handler can deal with the record:
```yaml
spring:
  kafka:
    consumer:
      value-deserializer: org.springframework.kafka.support.serializer.ErrorHandlingDeserializer
      properties:
        spring.deserializer.value.delegate.class: org.springframework.kafka.support.serializer.JsonDeserializer
        spring.json.trusted.packages: com.example.kpro
```
**Fix 2: retries with backoff, then a dead-letter topic (DLT):**
```java
@Bean
DefaultErrorHandler errorHandler(KafkaOperations<Object, Object> template) {
    var handler = new DefaultErrorHandler(new DeadLetterPublishingRecoverer(template),
                                          new FixedBackOff(1000L, 2));     // 2 retries, 1 s apart
    handler.addNotRetryableExceptions(IllegalArgumentException.class);    // bad data: don't retry
    return handler;
}
```
Boot wires a single `CommonErrorHandler` bean into the auto-configured container factory.

The listener throws on purpose:
```java
if (c.price() < 0) throw new IllegalArgumentException("negative price");          // not retried
if (c.title().contains("flaky")) throw new IllegalStateException("downstream down"); // retried, then DLT
```
and a DLT listener reads raw bytes:
```java
@KafkaListener(topics = "courses-dlt", groupId = "dlt-group",
               properties = "value.deserializer=org.apache.kafka.common.serialization.ByteArrayDeserializer")
public void onDlt(ConsumerRecord<String, byte[]> rec) {
    var ex  = rec.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_MESSAGE);
    var off = rec.headers().lastHeader(KafkaHeaders.DLT_ORIGINAL_OFFSET);
    ...
}
```
Real results:
```
RECV key=NEG p=2 off=7 ...                         ← delivered once
DLT p=2 original-offset=7 error=Listener method ... threw exception; negative price value={"courseId":"NEG",...}

RECV key=FLK p=0 off=14 ...   (×3: 1 try + 2 retries)
DLT p=0 original-offset=14 error=... downstream down value={"courseId":"FLK",...}

echo 'this is not json' | kafka-console-producer --topic courses
DLT p=0 original-offset=15 error=failed to deserialize value="dGhpcyBpcyBub3QganNvbg=="

RECV key=OK2 p=1 off=20 ...                        ← later records keep flowing, no loop
```
Findings:
1. **The DLT name in spring-kafka 3.3 is `<topic>-dlt`.**
   - I first declared `courses.DLT` (the name in many older tutorials). The recoverer instead published to **`courses-dlt`**, which the broker auto-created with 1 partition, with the warning `Destination resolver returned non-existent partition courses-dlt-2`.
   - The DLT should have **the same number of partitions** as the source topic, because the recoverer writes to the same partition number. Otherwise pass your own destination resolver.
2. **The poison pill's DLT value came out base64-encoded** (`dGhpcyBpcyBub3QganNvbg==` is "this is not json").
   - For deserialization failures the recoverer publishes the original `byte[]`, but the template's `JsonSerializer` wrote those bytes as a JSON string.
   - Fix (not run here): give the recoverer a template whose value serializer passes `byte[]` through, e.g. `DelegatingByTypeSerializer(Map.of(byte[].class, new ByteArraySerializer(), Course.class, new JsonSerializer<>()))`.
3. Retries here are **blocking**: partition 0 waits during FLK's 2 s of retries, while partitions 1 and 2 continue.
   - For long retries use **non-blocking retries** with `@RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 2))`.
   - Failed records go to retry topics (`courses-retry-0`, …) and finally `courses-dlt`, so the main partition isn't blocked. Per-key ordering is lost for retried records.

---

## 16. Delivery guarantees

| Guarantee | How | Risk |
|---|---|---|
| **At most once** | commit offset *before* processing / `acks=0` | messages can be lost |
| **At least once** (Spring default) | process, then commit; producer retries | **duplicates** (seen: DOWN3; a crash before commit redelivers) |
| **Exactly once** | idempotent producer + **transactions** (`spring.kafka.producer.transaction-id-prefix`) + consumers with `isolation.level=read_committed`; works for Kafka-to-Kafka (read-process-write) | more latency/complexity; side effects outside Kafka (DB, email) still need idempotency |

In practice: **at-least-once plus an idempotent consumer**. For example, store the processed `courseId`/event id with a unique constraint, or use upserts. Then a duplicate does no harm.

---

## 17. Serialization choices

| Option | Notes |
|---|---|
| `StringSerializer` + your own JSON (`ObjectMapper`) | simplest, no type headers |
| Spring `JsonSerializer` / `JsonDeserializer` | what the lecturer used; adds `__TypeId__` header |
| **Type mapping** | decouples class names: producer `spring.json.type.mapping=course:com.telusko.kafka.model.Course`, consumer `spring.json.type.mapping=course:com.mycompany.events.CourseEvent`; header then carries `course` |
| Default type, no headers | consumer `spring.json.value.default.type=com.x.Course`, `spring.json.use.type.headers=false` (e.g. for non-Spring producers) |
| **Avro / Protobuf + Schema Registry** | compact binary, schema evolution rules; common in large systems (Confluent / Apicurio registries) |

**Spring Kafka 4.x (Spring Boot 4)** moves to **Jackson 3**:
- New classes `JacksonJsonSerializer` / `JacksonJsonDeserializer` / `JacksonJsonSerde` were found in the `spring-kafka-4.2.1` jar.
- The old `JsonSerializer` is marked **`@Deprecated(since = "4.0", forRemoval = true)`** (checked with `javap`).
- When moving the lecturer's YAML to Boot 4, change the class names.

---

## 18. Testing with embedded Kafka

`spring-kafka-test` (already in the lecturer's pom) starts an in-memory Kafka broker for tests:
```java
@SpringBootTest(properties = "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}")
@EmbeddedKafka(partitions = 3, topics = {"courses", "courses-dlt"})
class KproApplicationTests {
    @Autowired KafkaTemplate<String, Course> template;
    @Autowired CourseListener listener;

    @Test
    void sendsAndReceives() throws Exception {
        template.send("courses", "T1", new Course("T1", "Test", "Me", 10)).get();
        await().atMost(Duration.ofSeconds(20))            // Awaitility: consumption is asynchronous
               .untilAsserted(() -> assertThat(listener.received()).anyMatch(s -> s.startsWith("T1@")));
    }
}
```
Real: `RECV key=T1 p=1 off=0 …`, `Tests run: 1, Failures: 0, Errors: 0`, **BUILD SUCCESS**. No external broker was needed.

The alternative is **Testcontainers** (`org.testcontainers:kafka`), which runs the real Kafka image in Docker.

---

## 19. Kafka in a microservice system

Applied to part 26's quiz app:
- question-service publishes `QuestionAdded` / `QuestionDeleted` events.
- quiz-service keeps its own copy of what it needs, so it **no longer fails when question-service is down**.
- An analytics service can subscribe with its own group without anyone changing the producer.

Related patterns:
- **Event-driven architecture**: services react to events instead of calling each other.
- **Outbox pattern**: write the DB row and an "outbox" row in one transaction, and a relay publishes the outbox to Kafka. This avoids "saved to DB but event lost" (or the reverse).
- **Saga (choreography)**: a multi-service workflow driven by events, with compensating events on failure.
- **Event sourcing / CQRS**: the event log is the source of truth; read models are built from it.

The wider ecosystem:
- **Kafka Streams** (stream processing library), Spring Cloud Stream (binder abstraction).
- **Kafka Connect** (move data between Kafka and databases/S3 without code).
- **Share groups** (queue-style consumption, KIP-932). The 4.4.0 download already contains `kafka-console-share-consumer` and `kafka-share-groups` tools.

---

## 20. Versions today (checked on Maven Central / Apache downloads, December 2026)

| | Lecture repo | Now |
|---|---|---|
| Spring Boot | 3.5.9 | 4.2.1 latest |
| spring-kafka | 3.3.11 | **4.2.1** latest (4.0 came with Boot 4) |
| kafka-clients | 3.9.1 | 4.4.0 |
| Kafka broker | (not in repo) | 4.4.0 (KRaft only) |
| JSON serializer | `JsonSerializer` | `JacksonJsonSerializer` (Jackson 3); old one deprecated for removal |

**Compatibility:** the 3.9.1 clients worked fine with the 4.4.0 broker here. Kafka keeps wire-protocol compatibility over wide version ranges. Kafka 4.0 dropped support for very old clients (pre-2.1 protocol versions).

---

## 21. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| `Connection to node -1 (localhost/127.0.0.1:9092) could not be established` | broker not running / wrong `bootstrap-servers` | start Kafka; check host and port |
| `{telusko=UNKNOWN_TOPIC_OR_PARTITION}` warning | topic doesn't exist yet | usually auto-created; better: `NewTopic` bean |
| `No type information in headers and no default type provided` (looping) | `JsonDeserializer` got a record without `__TypeId__` (non-JSON or foreign producer) | `ErrorHandlingDeserializer` + DLT; default type |
| `The class 'x.y.Course' is not in the trusted packages` | package not trusted | `spring.json.trusted.packages` |
| Class not found for `__TypeId__` | producer and consumer classes in different packages | type mapping |
| Second consumer gets `partitions assigned: []` | more consumers than partitions | add partitions (and use good keys) |
| Group "is rebalancing", nothing consumed for ~45 s | a crashed member still owns partitions until `session.timeout.ms` | wait; stop consumers gracefully |
| `InvalidReplicationFactorException` | replication factor > number of brokers | lower it (1 for local dev) |
| `Expiring N record(s) … ms has passed since batch creation` | broker unreachable longer than `delivery.timeout.ms` | handle the future; alert; outbox pattern |
| `The input line is too long.` (Windows .bat) | deep install path | unzip to `C:\kafka` or call `java -cp "libs/*" …` |
| Broker shuts down after deleting a topic on Windows (`AccessDeniedException … -delete`) | Windows can't rename open, memory-mapped log files | use Docker/WSL; delete leftover folders by hand and restart |
| `zookeeper-server-start: not found` | following a pre-4.0 tutorial | KRaft: `kafka-storage format` + `kafka-server-start` |

---

## Quick Revision

| Concept | One-liner |
|---|---|
| MOM / async messaging | producer publishes, broker stores, consumer subscribes; neither needs the other online |
| Kafka | distributed, partitioned, replicated commit log; records retained (7 days default), not deleted on read |
| Topic / partition / offset | stream / ordered unit of parallelism / position inside a partition |
| Key | same key → same partition → ordered; constant key → hot partition |
| Broker / cluster / replication | server / many servers / leader + followers, ISR |
| Consumer group | each partition → one consumer in the group; extra consumers idle; groups each get everything |
| Committed offset / lag | group's position (in `__consumer_offsets`) / how far behind |
| `auto-offset-reset` | only used when the group has no committed offset (`earliest` / `latest`) |
| KRaft | metadata inside Kafka via Raft; ZooKeeper removed in 4.0 |
| `KafkaTemplate.send(topic, key, value)` | async; returns `CompletableFuture<SendResult>`, so check it |
| `@KafkaListener(topics, groupId, concurrency)` | Spring-managed poll loop; one thread per partition |
| `JsonSerializer` + `__TypeId__` | type header; consumer needs trusted packages or type mapping |
| `NewTopic` / `TopicBuilder` | declare partitions/replicas; KafkaAdmin creates or increases at startup |
| Poison pill | undeserializable record; plain `JsonDeserializer` loops forever (22k errors/s here) |
| `ErrorHandlingDeserializer` | turns deserialization failures into handleable errors |
| `DefaultErrorHandler` + `DeadLetterPublishingRecoverer` | retry with backoff, then publish to `<topic>-dlt` (spring-kafka 3.3) |
| `@RetryableTopic` | non-blocking retries via retry topics |
| Producer timeouts | buffers and retries for `delivery.timeout.ms` (120 s), then drops with "Expiring … records" |
| Delivery semantics | at-most / at-least (default) / exactly-once (idempotence + transactions); make consumers idempotent |
| Testing | `@EmbeddedKafka` + Awaitility; or Testcontainers |
| Spring Kafka 4 | `JacksonJsonSerializer` (Jackson 3); `JsonSerializer` deprecated for removal |

---

## Check Yourself

1. What does asynchronous messaging solve that part 26's Feign calls didn't?
<details><summary>Answer</summary>Temporal decoupling: the producer doesn't wait for, or need, the consumer to be up. Messages wait in the topic, and a downed consumer catches up later (seen: lag 3, then C102–C104 processed after restart). Failures don't cascade.</details>

2. Why can several applications read the same Kafka message, unlike a classic queue?
<details><summary>Answer</summary>Kafka is a log: reading doesn't delete anything. Each consumer group keeps its own committed offset, so every group reads all records independently, until the retention period removes old segments.</details>

3. Define topic, partition and offset. Where is ordering guaranteed?
<details><summary>Answer</summary>A topic is a named stream. A partition is an ordered, append-only piece of a topic and the unit of parallelism. An offset is a record's position in its partition. Ordering is guaranteed only within a partition (the three <code>k1</code> records at offsets 0, 1, 2 of partition 2).</details>

4. A topic has 1 partition and you run 2 consumer instances in the same group. What happens?
<details><summary>Answer</summary>One gets <code>[telusko-0]</code>, the other <code>[]</code> and stays idle. Within a group a partition is owned by exactly one consumer.</details>

5. Why did all of the lecturer's records stay in one partition even after the topic had 3?
<details><summary>Answer</summary>Every record uses the constant key <code>"course"</code>; <code>hash(key) % 3</code> is always the same partition. Use a varying key such as <code>courseId</code>, or no key. (The consumers also hadn't refreshed metadata yet: <code>metadata.max.age.ms</code> is 5 min.)</details>

6. What did ZooKeeper do, and what replaced it?
<details><summary>Answer</summary>It stored cluster metadata and coordinated controller election. KRaft (KIP-500) replaced it: metadata lives in Kafka's own <code>__cluster_metadata</code> log using Raft. It was production-ready in 3.3, and ZooKeeper was removed in 4.0.</details>

7. What two steps start a fresh KRaft broker?
<details><summary>Answer</summary><code>kafka-storage format --standalone -t &lt;cluster-id&gt; -c config/server.properties</code> (once; the id comes from <code>kafka-storage random-uuid</code>), then <code>kafka-server-start config/server.properties</code>.</details>

8. How does the consumer's `JsonDeserializer` know to create a `Course`, and what can go wrong?
<details><summary>Answer</summary><code>JsonSerializer</code> adds a <code>__TypeId__</code> header with the class name, and the deserializer instantiates that class if its package is in <code>spring.json.trusted.packages</code>. It breaks when the consumer's class lives in another package (use type mapping) or when a record has no header (a poison pill).</details>

9. When does `auto-offset-reset: earliest` apply? What did the restart experiment show?
<details><summary>Answer</summary>Only when the group has no committed offset for a partition. After the restart the consumer resumed from committed offset 1 (C102–C104) and did not re-read C101.</details>

10. The broker is down and you call the lecturer's `/add-course`. What does the client see, and what really happens?
<details><summary>Answer</summary>It sees "Course message sent to kafka server" in 3 ms. The record sits in the producer buffer and is retried. It was delivered once the broker came back within 120 s. If the broker stays down longer, it's dropped with "Expiring 1 record(s) … 120000 ms has passed", and the lecturer's code never notices.</details>

11. Show two ways to find out whether a send succeeded.
<details><summary>Answer</summary>Asynchronously: <code>kafkaTemplate.send(...).whenComplete((result, ex) -&gt; …)</code> with partition/offset from <code>result.getRecordMetadata()</code>. Synchronously: <code>send(...).get(10, TimeUnit.SECONDS)</code>, which blocks and throws on failure or timeout.</details>

12. DOWN3's HTTP call returned 500, yet the record was consumed. Why, and what's the consequence?
<details><summary>Answer</summary>Only the <code>get()</code> wait timed out; the record stayed in the producer buffer and was sent when the broker returned. A client that retries creates a duplicate, so consumers must be idempotent (at-least-once delivery).</details>

13. Explain the poison-pill loop seen with the lecturer's consumer.
<details><summary>Answer</summary>A non-JSON record failed inside <code>poll()</code> with a plain <code>JsonDeserializer</code>. The error handler can't skip a record it never received, so the consumer re-fetched the same offset again and again: about 22,000 errors per second, a 2.2 GB log, and partition 0 stuck at offset 10.</details>

14. How do `ErrorHandlingDeserializer` and `DeadLetterPublishingRecoverer` fix it?
<details><summary>Answer</summary>The wrapper catches the deserialization exception and passes a null value plus an exception header to the container. The error handler then sends the record to the dead-letter topic and commits past it. Real: <code>DLT … error=failed to deserialize</code>, and OK2 was processed normally.</details>

15. What was the dead-letter topic called in spring-kafka 3.3.11, and why do its partitions matter?
<details><summary>Answer</summary><code>courses-dlt</code> (not <code>courses.DLT</code>). By default the recoverer writes to the same partition number as the original, so the DLT needs at least as many partitions; otherwise it warned "non-existent partition courses-dlt-2".</details>

16. With `FixedBackOff(1000L, 2)` and `addNotRetryableExceptions(IllegalArgumentException.class)`, how many times were NEG and FLK delivered?
<details><summary>Answer</summary>NEG (IllegalArgumentException) once, then straight to the DLT. FLK (IllegalStateException) 3 times (1 + 2 retries, 1 s apart), then the DLT.</details>

17. Why was the poison pill's value base64 in the DLT, and how do you fix it?
<details><summary>Answer</summary>The recoverer published the original <code>byte[]</code> through a template whose value serializer was <code>JsonSerializer</code>, which wrote the bytes as a base64 JSON string. Use a serializer that passes <code>byte[]</code> through, e.g. <code>DelegatingByTypeSerializer</code> mapping <code>byte[]</code> to <code>ByteArraySerializer</code>.</details>

18. Blocking retries (`DefaultErrorHandler`) vs `@RetryableTopic`?
<details><summary>Answer</summary>Blocking retries hold up the partition while retrying, but keep order. <code>@RetryableTopic</code> moves failed records to retry topics with delays, so the main partition keeps flowing; ordering for those records is lost.</details>

19. What does `concurrency = "3"` do, and when does more concurrency stop helping?
<details><summary>Answer</summary>It runs 3 consumers (threads) of the same group in one app, one partition each (<code>#1-0</code>, <code>#1-1</code>, <code>#1-2</code>). Beyond the number of partitions the extra threads are idle.</details>

20. Compare at-most-once, at-least-once and exactly-once in Kafka.
<details><summary>Answer</summary>At most once: commit before processing, so loss is possible. At least once: process then commit, with producer retries, so duplicates are possible (Spring's default). Exactly once: idempotent producer plus transactions and <code>read_committed</code> consumers, for Kafka-to-Kafka flows. External side effects still need idempotent handling.</details>

21. How did the test run without a real Kafka, and why is Awaitility needed?
<details><summary>Answer</summary><code>@EmbeddedKafka</code> from spring-kafka-test starts an in-memory broker, and <code>spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}</code> points the app at it. Consumption happens on another thread, later, so the test polls with <code>await().untilAsserted(…)</code> instead of asserting immediately.</details>

22. What changes when you move the lecturer's YAML to Spring Boot 4 / spring-kafka 4?
<details><summary>Answer</summary>Spring Kafka 4 uses Jackson 3: use <code>JacksonJsonSerializer</code>/<code>JacksonJsonDeserializer</code>. The old <code>JsonSerializer</code> is <code>@Deprecated(since="4.0", forRemoval=true)</code>. A Kafka 4.x broker is KRaft-only.</details>

23. Name two Windows-specific problems running the Kafka broker natively, and the practical advice.
<details><summary>Answer</summary>"The input line is too long" from the .bat scripts when installed in a deep path, and the broker shutting down when a topic is deleted (<code>AccessDeniedException</code> renaming the log folder). Advice: use Docker or WSL on Windows (or at least a short path like <code>C:\kafka</code>), and don't delete topics on a native Windows broker.</details>
