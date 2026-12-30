package de.cloudjah86.xbulkloader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Minimale Assert-Hilfen (kein JUnit noetig – Build laeuft offline). */
public final class TestSupport {

    private TestSupport() {
    }

    public static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    public static void assertEquals(Object expected, Object actual, String msg) {
        boolean eq = expected == null ? actual == null : expected.equals(actual);
        if (!eq) {
            throw new AssertionError(msg + " | erwartet=<" + expected + "> tatsaechlich=<" + actual + ">");
        }
    }

    public static String fixture(String name) {
        try {
            return new String(Files.readAllBytes(Paths.get("tests/fixtures/" + name)),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Fixture fehlt: " + name, e);
        }
    }
}
