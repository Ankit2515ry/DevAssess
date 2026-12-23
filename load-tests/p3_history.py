#!/usr/bin/env python3
"""P3.4b Submissions already in the database (from manual testing): end-to-end and grading times.

  python3 load-tests/p3_history.py [before]       before: an ISO time; default now. Read-only SQL.

Only submissions graded once (attempt 1, no regrade) count for end to end, because a regrade
changes graded_at.
"""
import sys

import perflib


def main():
    before = sys.argv[1] if len(sys.argv) > 1 else perflib.now_iso()
    rows = perflib.sql("submission", f"""
        select s.id, s.status, s.contest_id is not null, extract(epoch from s.submitted_at),
               extract(epoch from s.graded_at), extract(epoch from a.started_at), extract(epoch from a.finished_at),
               a.outcome, (select max(b.attempt) from grading_attempts b where b.submission_id = s.id)
        from submissions s left join grading_attempts a on a.submission_id = s.id and a.attempt = 1
        where s.submitted_at < '{before}'::timestamptz""")
    statuses, e2e, wait, grading, outcomes = {}, [], [], [], {}
    for _sid, status, contest, submitted, graded, started, finished, outcome, attempts in rows:
        statuses[status] = statuses.get(status, 0) + 1
        if outcome:
            outcomes[outcome] = outcomes.get(outcome, 0) + 1
        submitted = float(submitted)
        if status == "GRADED" and graded and attempts == "1":
            e2e.append(float(graded) - submitted)
        if started:
            wait.append(float(started) - submitted)
        if started and finished:
            grading.append(float(finished) - float(started))
    result = {"test": "P3.4b submission history (manual tests)", "env": perflib.env_record(), "before": before,
              "submissions": len(rows), "statuses": statuses, "attempt1Outcomes": outcomes,
              "endToEndSeconds": perflib.summary(e2e, 2), "waitBeforeGraderSeconds": perflib.summary(wait, 2),
              "gradingSeconds": perflib.summary(grading, 2)}
    path = perflib.write_json(perflib.RESULTS / "p3-4b-submission-history.json", result)
    print(f"{len(rows)} submissions: {statuses}")
    print(f"end to end (graded once): {result['endToEndSeconds']}")
    print(f"wait before grader: {result['waitBeforeGraderSeconds']}")
    print(f"grading: {result['gradingSeconds']}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
