package dev.devassess.submission.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class FingerprintTest {

    private static final String SOLUTION = """
            class Limiter {
                private final Map<String, Window> windows = new HashMap<>();
                synchronized boolean allow(String customer, long now) {
                    Window window = windows.get(customer);
                    if (window == null || now - window.start >= 60_000) {
                        window = new Window(now);
                        windows.put(customer, window);
                    }
                    if (window.count >= 10) {
                        return false;
                    }
                    window.count++;
                    return true;
                }
                int size() {
                    int total = 0;
                    for (Window w : windows.values()) {
                        total += w.count;
                    }
                    return total;
                }
            }
            """;

    @Test
    void newNamesAndCommentsDoNotHideACopy() {
        String copy = SOLUTION.replace("window", "slot").replace("customer", "client").replace("total", "sum")
                .replace("int size() {", "// counts everything\n\n    int howMany()  { /* loop */").replace("    ", "  ");
        assertThat(similarity(SOLUTION, copy)).isGreaterThan(90);
    }

    @Test
    void anotherWayToSolveItIsNotSimilar() {
        assertThat(similarity(SOLUTION, """
                const limits = new Redis();
                export async function allow(customer, now) {
                  const key = `limit:${customer}:${Math.floor(now / 60000)}`;
                  const used = await limits.incr(key);
                  if (used === 1) { await limits.expire(key, 60); }
                  return used <= 10;
                }
                app.use(async (req, res, next) => {
                  const ok = await allow(req.get('x-customer'), Date.now());
                  if (!ok) { res.status(429).json({ error: 'slow down' }); return; }
                  next();
                });
                """)).isLessThan(30);
    }

    @Test
    void theStarterAndVeryShortChangesDoNotCount() {
        Set<Long> changed = Fingerprint.of(List.of(new CodeChange("A.java", CodeChange.Kind.MODIFIED, SOLUTION,
                SOLUTION.replace("return total;", "return total + 1;"), false)));
        assertThat(changed.size()).isLessThan(Fingerprint.MIN_HASHES);
        assertThat(Fingerprint.similarity(changed, changed)).isZero();
    }

    @Test
    void strangeTextIsNotSlow() {
        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            Fingerprint.of("\"" + "\\".repeat(200_000));
            Fingerprint.of("/*".repeat(20_000));
            Fingerprint.of("'a".repeat(100_000));
        });
    }

    private static int similarity(String a, String b) {
        return Fingerprint.similarity(Fingerprint.of(a), Fingerprint.of(b));
    }
}
