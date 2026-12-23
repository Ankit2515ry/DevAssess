package dev.devassess.loadtests;

import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.group;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.core.CoreDsl.uniformRandomSwitch;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;
import io.gatling.javaapi.http.HttpProtocolBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * P2.1 API capacity: GET requests through edge-gateway at a fixed arrival rate (open model).
 *
 * <p>System properties: workload (catalog, me, sessions or mix), rate (requests per second),
 * settle and duration (seconds), baseUrl, cookieFile. The settle phase uses other request names,
 * so its results stay out of the measured numbers. The session cookie is read from the file
 * that dev/api.sh login writes; it is never printed.
 */
public class ApiCapacitySimulation extends Simulation {

    private static final String BASE_URL = System.getProperty("baseUrl", "http://127.0.0.1:8080");
    private static final String WORKLOAD = System.getProperty("workload", "mix");
    private static final double RATE = Double.parseDouble(System.getProperty("rate", "25"));
    private static final int SETTLE = Integer.getInteger("settle", 15);
    private static final int DURATION = Integer.getInteger("duration", 60);
    private static final String COOKIE = readCookie(System.getProperty("cookieFile", "../../dev/.run/session-cookie"));

    private final HttpProtocolBuilder protocol = http.baseUrl(BASE_URL)
            .acceptHeader("application/json")
            .header("Cookie", COOKIE)
            .disableWarmUp()             // no request to an outside address before the test
            .disableCaching()
            .shareConnections()          // a pool of keep-alive connections, like many clients
            .maxConnectionsPerHost(64);

    {
        // the groups give overall percentiles; for one request, a group's time is that request's time
        ScenarioBuilder settle = scenario("settle").exec(group("settle").on(requests("settle ")));
        ScenarioBuilder measure = scenario("measure").exec(group("measure").on(requests("")));
        setUp(settle.injectOpen(constantUsersPerSec(RATE).during(SETTLE).randomized())
                .andThen(measure.injectOpen(constantUsersPerSec(RATE).during(DURATION).randomized())))
                .protocols(protocol);
    }

    private static ChainBuilder requests(String prefix) {
        ChainBuilder catalog = get(prefix + "catalog", "/api/v1/challenges");
        ChainBuilder me = get(prefix + "me", "/api/v1/me");
        ChainBuilder sessions = get(prefix + "sessions", "/api/v1/me/sessions?limit=50");
        return switch (WORKLOAD) {
            case "catalog" -> catalog;
            case "me" -> me;
            case "sessions" -> sessions;
            // the catalog twice: half of the requests, like a page that lists challenges most often
            case "mix" -> exec(uniformRandomSwitch().on(catalog, catalog, me, sessions));
            default -> throw new IllegalArgumentException("workload must be catalog, me, sessions or mix");
        };
    }

    private static ChainBuilder get(String name, String path) {
        return exec(http(name).get(path).check(status().is(200)));
    }

    private static String readCookie(String file) {
        try {
            Matcher m = Pattern.compile("cookie\\s*=\\s*\"([^\"]*)\"").matcher(Files.readString(Path.of(file)));
            if (m.find() && m.group(1).contains("RJSESSION=")) {
                return m.group(1);
            }
        } catch (IOException e) {
            // explained below
        }
        throw new IllegalStateException("No sign-in in " + file + ". Sign in on the web page, then run dev/api.sh login");
    }
}
