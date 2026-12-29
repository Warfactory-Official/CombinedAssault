package com.wf.combinedassault.hud;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An unknown name fails the whole layout, and only in the client. */
class LayoutSignalTest {

    private static final Pattern USED = Pattern.compile("(?<![\\w.])(?!key\\.)[\\w.]*vehicle\\.\\w+(?![\\w/]|\\.\\w)");
    private static final Pattern SIGNAL = Pattern.compile("Signals\\.\\w+\\(VEHICLE,\\s*\"(\\w+)\"");

    @Test
    void layoutsNameRegisteredVehicleSignals() throws IOException {
        Path root = Path.of("src/main");
        while (!Files.isDirectory(root.resolve("java"))) {
            root = Path.of("..").resolve(root);
        }
        Set<String> known = new HashSet<>();
        for (Path java : files(root.resolve("java"), ".java")) {
            Matcher m = SIGNAL.matcher(Files.readString(java));
            while (m.find()) {
                known.add("vehicle." + m.group(1));
            }
        }
        Set<String> unknown = new TreeSet<>();
        int used = 0;
        for (Path json : files(root.resolve("resources"), ".json")) {
            if (!json.toString().contains("wf_ui")) {
                continue;
            }
            Matcher m = USED.matcher(Files.readString(json));
            while (m.find()) {
                used++;
                if (!known.contains(m.group())) {
                    unknown.add(json.getFileName() + ": " + m.group());
                }
            }
        }
        assertTrue(used > 100, "only " + used + " uses found");
        assertEquals(Set.of(), unknown);
    }

    private static List<Path> files(Path dir, String suffix) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> p.toString().endsWith(suffix)).toList();
        }
    }
}
