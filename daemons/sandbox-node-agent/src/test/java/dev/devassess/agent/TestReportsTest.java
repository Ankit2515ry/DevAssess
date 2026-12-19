package dev.devassess.agent;

import static org.assertj.core.api.Assertions.assertThat;

import dev.devassess.agent.TestReports.TestCase;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class TestReportsTest {

    @Test
    void readsNamesResultsAndMessages() {
        assertThat(parse("""
                <testsuite name="s" tests="4">
                  <testcase classname="a.FooTest" name="works" time="1.234"><system-out>x</system-out></testcase>
                  <testcase classname="a.FooTest" name="fails" time="0.5">
                    <failure message="expected &lt;400&gt;" type="T">stack</failure></testcase>
                  <testcase classname="a.FooTest" name="breaks"><error type="java.lang.Boom"/></testcase>
                  <testcase classname="a.FooTest" name="later"><skipped/></testcase>
                </testsuite>
                """)).containsExactly(
                new TestCase("a.FooTest", "works", "PASSED", null, 1234),
                new TestCase("a.FooTest", "fails", "FAILED", "expected <400>", 500),
                new TestCase("a.FooTest", "breaks", "FAILED", "java.lang.Boom", 0),
                new TestCase("a.FooTest", "later", "SKIPPED", null, 0));
    }

    @Test
    void neverReadsOtherFiles() {
        List<TestCase> tests = parse("""
                <!DOCTYPE x [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <testsuite><testcase name="t"><failure message="m">&secret;</failure></testcase></testsuite>
                """);

        assertThat(tests.toString()).doesNotContain("root:");
    }

    @Test
    void damagedAndHugeReportsDoNoHarm() {
        assertThat(parse("<testsuite><testcase name='ok'></testcase><testcase")).hasSize(1);
        assertThat(parse("no xml")).isEmpty();
        assertThat(parse("<s><testcase name='" + "x".repeat(50_000) + "'></testcase></s>").getFirst().name())
                .hasSizeLessThan(1100);
        assertThat(parse("<s>" + "<testcase name='a'></testcase>".repeat(2000) + "</s>")).hasSize(500);
    }

    private static List<TestCase> parse(String xml) {
        return TestReports.parse(List.of(xml.getBytes(StandardCharsets.UTF_8)));
    }
}
