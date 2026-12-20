"""Started by contest-rehearsal.sh. Uses only the Python that comes with Ubuntu."""
import json
import random
import subprocess
import sys
import time
import uuid
from datetime import datetime, timezone
from decimal import ROUND_HALF_UP, Decimal

COMPOSE = ["docker", "compose", "-f", "dev/compose.yml"]
NAMES = ["Aarav", "Bianca", "Chen", "Dora", "Emil", "Farah", "Goran", "Hana", "Ivan", "Julia", "Kofi", "Lena",
         "Mateo", "Nora", "Omar", "Priya", "Quinn", "Rosa", "Sven", "Tara", "Umar", "Vera", "Wei", "Xenia", "Yusuf",
         "Zoe", "Amara", "Bruno", "Clara", "Deniz"]
# Always the same people for the same number, so a second run does not invent 30 more
PEOPLE = [(str(uuid.uuid5(uuid.NAMESPACE_URL, f"devassess-rehearsal-{i}")), f"{name} (test)")
          for i, name in enumerate(NAMES)]


def sql(database, query, **values):
    arguments = [part for name, value in values.items() for part in ("-v", f"{name}={value}")]
    done = subprocess.run(COMPOSE + ["exec", "-T", "postgres", "psql", "-U", "postgres", "-d", database, "-XAtq",
                                     "-v", "ON_ERROR_STOP=1"] + arguments,
                          input=query, capture_output=True, text=True)
    if done.returncode:
        sys.exit("The database did not answer: " + done.stderr.strip())
    return [json.loads(line) for line in done.stdout.splitlines() if line]


def contest_of(slug):
    found = sql("leaderboard", """
        SELECT json_build_object('id', id, 'title', title, 'start', extract(epoch FROM starts_at),
            'end', extract(epoch FROM ends_at), 'now', extract(epoch FROM now()),
            'final', EXISTS (SELECT 1 FROM contest_results r WHERE r.contest_id = c.id AND finalized_at IS NOT NULL),
            'problems', (SELECT json_object_agg(challenge_version_id, points) FROM contest_problems p
                         WHERE p.contest_id = c.id))
        FROM contests c WHERE slug = :'slug';""", slug=slug)
    if not found:
        sys.exit(f"leaderboard-service does not know the contest '{slug}'. Was it running when you created it?")
    return found[0]


class Kafka:
    """One producer program inside of the Kafka container; each line is one event."""

    def __init__(self, topic):
        self.process = subprocess.Popen(COMPOSE + [
            "exec", "-T", "kafka", "/opt/kafka/bin/kafka-console-producer.sh", "--bootstrap-server", "localhost:9092",
            "--topic", topic, "--reader-property", "parse.key=true", "--reader-property", "key.separator=|"],
            stdin=subprocess.PIPE, text=True, stdout=subprocess.DEVNULL)

    def send(self, key, kind, aggregate, data):
        event = {"eventId": str(uuid.uuid4()), "type": kind, "version": 1, "occurredAt": now(),
                 "producer": "contest-rehearsal", "aggregateType": aggregate, "aggregateId": key, "data": data}
        self.process.stdin.write(key + "|" + json.dumps(event) + "\n")
        self.process.stdin.flush()

    def close(self):
        self.process.stdin.close()
        if self.process.wait():
            sys.exit("Kafka did not take the events. Is it running?")


def now():
    return datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")


def play(slug, seconds):
    contest = contest_of(slug)
    if not contest["start"] <= contest["now"] < contest["end"]:
        sys.exit("The contest is not running now. Start this script between its start and its end.")
    seconds = min(seconds, int(contest["end"] - contest["now"]) - 5)
    if seconds < 5:
        sys.exit("The contest ends in a few seconds. That is too late.")
    users = Kafka("identity.user-events.v1")
    for person, name in PEOPLE:
        users.send(person, "UserRegistered", "user", {"userId": person, "displayName": name, "email": None})
    users.close()

    chance = random.Random()
    problems = list(contest["problems"])
    steps = []
    for person, _ in PEOPLE:
        skill = chance.random()
        for problem in problems:
            for _ in range(chance.randint(0 if problem != problems[0] else 1, 4)):
                steps.append((chance.uniform(0, seconds), person, problem, skill))
    steps.sort()
    print(f"{len(PEOPLE)} people make {len(steps)} submissions in the next {seconds} seconds. Watch /contests/{slug}")
    events = Kafka("submission.events.v1")
    begin = time.monotonic()
    for number, (at, person, problem, skill) in enumerate(steps, 1):
        time.sleep(max(0.0, at - (time.monotonic() - begin)))
        submission = str(uuid.uuid4())
        session = str(uuid.uuid4())
        common = {"submissionId": submission, "sessionId": session, "userId": person, "challengeVersionId": problem,
                  "kind": "MANUAL", "contestId": contest["id"]}
        events.send(session, "SubmissionAccepted", "submission", common | {"source": "USER", "submittedAt": now()})
        score = min(100, max(0, round((skill + at / seconds + chance.uniform(-0.5, 0.5)) * 10) * 10))
        events.send(session, "SubmissionGraded", "submission", common | {
            "attempt": 1, "score": score, "maxScore": 100, "integrityReview": False, "gradedAt": now()})
        if number % 10 == 0 or number == len(steps):
            print(f"  {number} of {len(steps)} results sent", flush=True)
    events.close()
    print(f"Done. After the end of the contest: dev/contest-rehearsal.sh check {slug}")


def check(slug):
    """Calculates the ranking again, in another language and without the SQL of leaderboard-service."""
    contest = contest_of(slug)
    if not contest["final"]:
        sys.exit("The ranking is not final yet. Wait until the page says \"These are the final results\".")
    rows = sql("leaderboard", """
        SELECT json_build_object('user', user_id, 'problem', challenge_version_id, 'score', score::text,
            'max', max_score::text, 'at', extract(epoch FROM submitted_at)::text, 'id', submission_id)
        FROM contest_submissions WHERE contest_id = :'id' AND state = 'GRADED';""", id=contest["id"])
    rows.sort(key=lambda row: (Decimal(row["at"]), row["id"]))
    best, wasted = {}, {}
    for row in rows:
        key = (row["user"], row["problem"])
        points = (Decimal(row["score"]) / Decimal(row["max"]) * contest["problems"][row["problem"]]).quantize(
            Decimal("0.01"), ROUND_HALF_UP)
        before, _ = best.setdefault(key, (Decimal(0), 0))
        if points > before:
            seconds = int(max(Decimal(0), Decimal(row["at"]) - Decimal(str(contest["start"]))))
            best[key] = (points, seconds + 300 * wasted.get(key, 0))
        else:
            wasted[key] = wasted.get(key, 0) + 1
    totals = {}
    for (user, _), (points, penalty) in best.items():
        old = totals.get(user, (Decimal(0), 0))
        totals[user] = (old[0] + points, old[1] + penalty)
    expected = {user: (1 + sum(other[0] > mine[0] or other[0] == mine[0] and other[1] < mine[1]
                               for other in totals.values()), *mine) for user, mine in totals.items()}
    stored = {row["user"]: (row["rank"], Decimal(row["points"]), row["penalty"]) for row in sql("leaderboard", """
        SELECT json_build_object('user', user_id, 'rank', rank, 'points', points::text, 'penalty', penalty_seconds)
        FROM final_standings WHERE contest_id = :'id';""", id=contest["id"])}
    wrong = [user for user in expected.keys() | stored.keys() if expected.get(user) != stored.get(user)]
    print(f"{contest['title']}: {len(rows)} results of {len(expected)} people calculated again.")
    for user in wrong[:10]:
        print(f"  {user}: calculated {expected.get(user)}, stored {stored.get(user)}")
    if wrong:
        sys.exit(f"DIFFERENT: {len(wrong)} people")
    print("SAME: the final ranking is correct.")


arguments = sys.argv[1:]
if len(arguments) == 2 and arguments[0] == "check":
    check(arguments[1])
elif len(arguments) in (1, 2) and (len(arguments) == 1 or arguments[1].isdigit()) and arguments[0][:1] != "-":
    play(arguments[0], int(arguments[1]) if len(arguments) == 2 else 120)
else:
    sys.exit("Usage: dev/contest-rehearsal.sh <contest> [seconds]   or: dev/contest-rehearsal.sh check <contest>")
