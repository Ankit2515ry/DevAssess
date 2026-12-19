-- Example challenges for local runs only: the "dev" and "local" profiles add this folder to Flyway.
-- R__ files run again whenever they change, so every insert must be safe to repeat.
-- Keys, hashes and digests are placeholders until the challenge tools exist (Phase 2).

INSERT INTO stack_profiles (id, family, image_digest, reservation_mb, limit_mb, visible_test_command, status) VALUES
    ('java-spring-maven@1', 'java-spring-maven', 'placeholder', 2560, 3072, 'mvn -o -q test', 'ACTIVE'),
    ('python-django@1',     'python-django',     'placeholder',  768, 1024, 'pytest',         'ACTIVE'),
    ('node-express@1',      'node-express',      'placeholder',  768, 1024, 'npm test',       'ACTIVE')
ON CONFLICT DO NOTHING;

INSERT INTO challenges (id, slug, title, difficulty, tags, status, current_version, created_by) VALUES
    ('01980000-0000-7000-8000-000000000001', 'todo-api-validation', 'Reject invalid todo items', 'EASY', '{rest,validation}', 'PUBLISHED', 1, '00000000-0000-0000-0000-000000000000'),
    ('01980000-0000-7000-8000-000000000002', 'orders-n-plus-one', 'Make the order list fast', 'MEDIUM', '{jpa,performance}', 'PUBLISHED', 1, '00000000-0000-0000-0000-000000000000'),
    ('01980000-0000-7000-8000-000000000003', 'library-loans', 'Add loans to the library API', 'EASY', '{rest,database}', 'PUBLISHED', 1, '00000000-0000-0000-0000-000000000000'),
    ('01980000-0000-7000-8000-000000000004', 'payment-idempotency', 'Stop charging customers twice', 'HARD', '{rest,concurrency}', 'PUBLISHED', 1, '00000000-0000-0000-0000-000000000000'),
    ('01980000-0000-7000-8000-000000000005', 'rate-limiter', 'Limit requests per customer', 'MEDIUM', '{concurrency,performance}', 'PUBLISHED', 1, '00000000-0000-0000-0000-000000000000'),
    ('01980000-0000-7000-8000-000000000006', 'ticket-booking-race', 'Never sell the same seat twice', 'HARD', '{database,concurrency}', 'PUBLISHED', 1, '00000000-0000-0000-0000-000000000000'),
    ('01980000-0000-7000-8000-000000000007', 'url-shortener', 'Build a URL shortener', 'EASY', '{rest,database}', 'PUBLISHED', 1, '00000000-0000-0000-0000-000000000000'),
    ('01980000-0000-7000-8000-000000000008', 'draft-search-api', 'Draft: search API', 'MEDIUM', '{rest}', 'DRAFT', NULL, '00000000-0000-0000-0000-000000000000'),
    ('01980000-0000-7000-8000-000000000009', 'retired-csv-import', 'Retired: CSV import', 'EASY', '{files}', 'RETIRED', 1, '00000000-0000-0000-0000-000000000000')
ON CONFLICT DO NOTHING;

INSERT INTO challenge_versions (id, challenge_id, version, status, manifest, ticket_key, time_limit_minutes, ai_policy, source_commit, published_at) VALUES
    ('01980000-0000-7000-9000-000000000001', '01980000-0000-7000-8000-000000000001', 1, 'PUBLISHED', '{}', 'challenges/todo-api-validation/v1/ticket.md', 60, 'HINTS', repeat('0', 40), now()),
    ('01980000-0000-7000-9000-000000000002', '01980000-0000-7000-8000-000000000002', 1, 'PUBLISHED', '{}', 'challenges/orders-n-plus-one/v1/ticket.md', 90, 'CONCEPTS', repeat('0', 40), now()),
    ('01980000-0000-7000-9000-000000000003', '01980000-0000-7000-8000-000000000003', 1, 'PUBLISHED', '{}', 'challenges/library-loans/v1/ticket.md', 75, 'HINTS', repeat('0', 40), now()),
    ('01980000-0000-7000-9000-000000000004', '01980000-0000-7000-8000-000000000004', 1, 'PUBLISHED', '{}', 'challenges/payment-idempotency/v1/ticket.md', 120, 'OFF', repeat('0', 40), now()),
    ('01980000-0000-7000-9000-000000000005', '01980000-0000-7000-8000-000000000005', 1, 'PUBLISHED', '{}', 'challenges/rate-limiter/v1/ticket.md', 90, 'CONCEPTS', repeat('0', 40), now()),
    ('01980000-0000-7000-9000-000000000006', '01980000-0000-7000-8000-000000000006', 1, 'PUBLISHED', '{}', 'challenges/ticket-booking-race/v1/ticket.md', 120, 'OFF', repeat('0', 40), now()),
    ('01980000-0000-7000-9000-000000000007', '01980000-0000-7000-8000-000000000007', 1, 'PUBLISHED', '{}', 'challenges/url-shortener/v1/ticket.md', 60, 'FULL', repeat('0', 40), now()),
    ('01980000-0000-7000-9000-000000000008', '01980000-0000-7000-8000-000000000008', 1, 'VALIDATED', '{}', 'challenges/draft-search-api/v1/ticket.md', 90, 'HINTS', repeat('0', 40), NULL),
    ('01980000-0000-7000-9000-000000000009', '01980000-0000-7000-8000-000000000009', 1, 'RETIRED', '{}', 'challenges/retired-csv-import/v1/ticket.md', 60, 'HINTS', repeat('0', 40), now())
ON CONFLICT DO NOTHING;

INSERT INTO challenge_stacks (version_id, stack_profile, starter_key, starter_sha256, starter_manifest_key, grading_mode, editable, deny) VALUES
    ('01980000-0000-7000-9000-000000000001', 'java-spring-maven@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000002', 'java-spring-maven@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000003', 'python-django@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000004', 'java-spring-maven@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000004', 'node-express@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000005', 'node-express@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000006', 'java-spring-maven@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000006', 'python-django@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000007', 'java-spring-maven@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000007', 'python-django@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000007', 'node-express@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000008', 'java-spring-maven@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}'),
    ('01980000-0000-7000-9000-000000000009', 'java-spring-maven@1', 'placeholder', repeat('0', 64), 'placeholder', 'BLACK_BOX', '{src/**}', '{}')
ON CONFLICT DO NOTHING;
