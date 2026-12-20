package dev.devassess.agent;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads JUnit XML reports. The candidate can write anything into these files, so every text is
 * shortened, and the parser never follows references to other files ("XXE" attacks).
 */
final class TestReports {

    private static final int MAX_TESTS = 500;
    private static final int MAX_TEXT = 1000;
    private static final XMLInputFactory XML = XMLInputFactory.newFactory();

    static {
        XML.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        XML.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    }

    /** @param status PASSED, FAILED or SKIPPED */
    record TestCase(String suite, String name, String status, String message, long durationMs) {
    }

    private TestReports() {
    }

    static List<TestCase> parse(List<byte[]> reports) {
        List<TestCase> tests = new ArrayList<>();
        for (byte[] report : reports) {
            try {
                parse(report, tests);
            } catch (XMLStreamException | RuntimeException e) {
                // half written or not a report: keep what we have
            }
        }
        return tests;
    }

    private static void parse(byte[] report, List<TestCase> tests) throws XMLStreamException {
        XMLStreamReader reader = XML.createXMLStreamReader(new ByteArrayInputStream(report));
        String suite = null;
        String name = null;
        String status = null;
        String message = null;
        long duration = 0;
        while (reader.hasNext() && tests.size() < MAX_TESTS) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "testcase" -> {
                        suite = text(reader.getAttributeValue(null, "classname"));
                        name = text(reader.getAttributeValue(null, "name"));
                        String file = reader.getAttributeValue(null, "file");
                        if (file != null) {   // Node: the class is only a group of tests, or "test" without one
                            name = suite.isEmpty() || suite.equals("test") ? name : text(suite + " > " + name);
                            suite = text(file.substring(file.lastIndexOf('/') + 1));
                        }
                        duration = milliseconds(reader.getAttributeValue(null, "time"));
                        status = "PASSED";
                        message = null;
                    }
                    case "failure", "error" -> {
                        status = "FAILED";
                        String text = reader.getAttributeValue(null, "message");
                        message = text(text != null ? text : reader.getAttributeValue(null, "type"));
                    }
                    case "skipped" -> status = "SKIPPED";
                    default -> {
                    }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT && reader.getLocalName().equals("testcase")) {
                tests.add(new TestCase(suite, name, status, message, duration));
            }
        }
    }

    private static String text(String value) {
        return value == null ? "" : value.length() > MAX_TEXT ? value.substring(0, MAX_TEXT) + "…" : value;
    }

    private static long milliseconds(String seconds) {
        try {
            return seconds == null ? 0 : Math.round(Double.parseDouble(seconds.replace(",", "")) * 1000);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
