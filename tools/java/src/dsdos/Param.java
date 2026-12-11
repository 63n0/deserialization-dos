package dsdos;

/** A technique parameter. Names follow the vocabulary in tools/SPEC.md. */
final class Param {
    final String name;
    final String type;
    final long defaultValue;
    final long min;
    final long max;
    final String description;

    Param(String name, String type, long defaultValue, long min, long max, String description) {
        this.name = name;
        this.type = type;
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
        this.description = description;
    }
}
