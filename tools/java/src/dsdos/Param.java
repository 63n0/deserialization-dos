package dsdos;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A technique parameter: an integer within a range, one of a fixed set of choices, or a free-form
 * string that the technique validates itself (used for a value whose grammar is richer than a list,
 * such as a trampoline chain). Names follow the vocabulary in tools/SPEC.md.
 */
final class Param {
    final String name;
    final String type;
    final Object defaultValue;
    final long min;
    final long max;
    final List<String> choices;
    final String description;

    private Param(String name, String type, Object defaultValue, long min, long max,
            List<String> choices, String description) {
        this.name = name;
        this.type = type;
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
        this.choices = choices;
        this.description = description;
    }

    static Param integer(String name, long defaultValue, long min, long max, String description) {
        return new Param(name, "integer", defaultValue, min, max, Collections.<String>emptyList(), description);
    }

    static Param choice(String name, String defaultValue, String[] choices, String description) {
        return new Param(name, "choice", defaultValue, 0, 0, Arrays.asList(choices), description);
    }

    static Param string(String name, String defaultValue, String description) {
        return new Param(name, "string", defaultValue, 0, 0, Collections.<String>emptyList(), description);
    }

    /** Parses a value given on the command line; returns null if it is not valid. */
    Object parse(String value) {
        if (type.equals("choice")) {
            return choices.contains(value) ? value : null;
        }
        if (type.equals("string")) {
            return value.isEmpty() ? null : value;
        }
        try {
            long n = Long.parseLong(value);
            return n < min || n > max ? null : n;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    String constraint() {
        if (type.equals("choice")) {
            StringBuilder sb = new StringBuilder("one of ");
            for (int i = 0; i < choices.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(choices.get(i));
            }
            return sb.toString();
        }
        if (type.equals("string")) {
            return "a non-empty value";
        }
        return "an integer between " + min + " and " + max;
    }
}
