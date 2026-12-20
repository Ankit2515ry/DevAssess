package dev.devassess.grading.engine;

import dev.devassess.grading.model.TestResult;
import dev.devassess.grading.model.TestResult.Status;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads JUnit XML files. The candidate's code may have written them, so links are never followed,
 * sizes are limited, and the parser does not load anything that a file refers to.
 */
final class JUnitReports {

    private static final long MAX_FILE = 5 * 1024 * 1024;
    private static final int MAX_FILES = 500;
    private static final int MAX_TESTS = 5000;
    private static final int MAX_MESSAGE = 2000;
    private static final XMLInputFactory XML = XMLInputFactory.newFactory();

    static {
        XML.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        XML.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    }

    private JUnitReports() {
    }

    /** @param root a folder that the candidate could write to; path leads from there to the reports */
    static List<TestResult> read(Path root, String path) throws IOException {
        List<TestResult> tests = new ArrayList<>();
        Path folder = root;
        for (Path part : Path.of(path)) {
            folder = folder.resolve(part);
            if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) {
                return tests;
            }
        }
        List<Path> reports = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.xml")) {
            for (Path file : files) {
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= MAX_FILE
                        && reports.size() < MAX_FILES) {
                    reports.add(file);
                }
            }
        }
        reports.sort(null);
        for (Path report : reports) {
            try {
                parse(Files.readAllBytes(report), tests);
            } catch (XMLStreamException | RuntimeException e) {
                // half written or not a report: its tests count as missing
            }
        }
        return tests;
    }

    static void parse(byte[] report, List<TestResult> tests) throws XMLStreamException {
        XMLStreamReader reader = XML.createXMLStreamReader(new ByteArrayInputStream(report));
        String id = null;
        Status status = null;
        String message = null;
        long duration = 0;
        while (reader.hasNext() && tests.size() < MAX_TESTS) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "testcase" -> {
                        id = id(reader.getAttributeValue(null, "file"), reader.getAttributeValue(null, "classname"),
                                reader.getAttributeValue(null, "name"));
                        duration = milliseconds(reader.getAttributeValue(null, "time"));
                        status = Status.PASSED;
                        message = null;
                    }
                    case "failure", "error" -> {
                        status = reader.getLocalName().equals("error") ? Status.ERROR : Status.FAILED;
                        String text = reader.getAttributeValue(null, "message");
                        message = shorten(text != null ? text : reader.getAttributeValue(null, "type"));
                    }
                    case "skipped" -> status = Status.SKIPPED;
                    default -> {
                    }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT && reader.getLocalName().equals("testcase")) {
                tests.add(new TestResult(id, status, duration, message));
            }
        }
    }

    /**
     * dev.devassess.TodoTest and "rejects()" become TodoTest#rejects, whatever tool wrote the report.
     * Only Node writes the file: there, the class is the name of the group, or "test" without a group.
     */
    private static String id(String file, String className, String name) {
        if (file != null) {
            String group = className == null || className.equals("test") ? "" : className + " > ";
            return shorten(file.substring(file.lastIndexOf('/') + 1).replaceFirst("\\..*", "") + "#" + group + name);
        }
        String simple = className == null ? "" : className.substring(className.lastIndexOf('.') + 1);
        return shorten(simple + "#" + (name == null ? "" : name.replaceFirst("\\(\\)$", "")));
    }

    private static String shorten(String text) {
        return text == null || text.length() <= MAX_MESSAGE ? text : text.substring(0, MAX_MESSAGE) + "…";
    }

    private static long milliseconds(String seconds) {
        try {
            return seconds == null ? 0 : Math.round(Double.parseDouble(seconds.replace(",", "")) * 1000);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
