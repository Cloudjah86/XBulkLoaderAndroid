package de.cloudjah86.xbulkloader;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Fuehrt alle public static void test*()-Methoden aus ParserTests aus. */
public final class TestRunner {

    public static void main(String[] args) {
        List<Method> tests = new ArrayList<Method>();
        for (Class<?> c : new Class<?>[]{ParserTests.class, AccessTests.class, DownloadTests.class}) {
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isPublic(m.getModifiers()) && Modifier.isStatic(m.getModifiers())
                        && m.getParameterTypes().length == 0 && m.getReturnType() == void.class) {
                    tests.add(m);
                }
            }
        }
        java.util.Collections.sort(tests, new java.util.Comparator<Method>() {
            @Override
            public int compare(Method a, Method b) {
                return a.getName().compareTo(b.getName());
            }
        });

        int passed = 0;
        List<String> failures = new ArrayList<String>();
        for (Method m : tests) {
            try {
                m.invoke(null);
                passed++;
                System.out.println("  OK    " + m.getName());
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                failures.add(m.getName() + ": " + cause);
                System.out.println("  FAIL  " + m.getName() + " -> " + cause.getMessage());
            } catch (IllegalAccessException e) {
                failures.add(m.getName() + ": " + e);
            }
        }
        System.out.println();
        System.out.println(passed + " bestanden, " + failures.size() + " fehlgeschlagen, "
                + tests.size() + " gesamt");
        if (!failures.isEmpty()) {
            System.exit(1);
        }
    }
}
