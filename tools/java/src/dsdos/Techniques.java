package dsdos;

import java.util.Arrays;
import java.util.List;

/** All techniques supported by the Java tool. */
final class Techniques {
    private Techniques() {}

    static final List<Technique> ALL = Arrays.<Technique>asList(
            new SerialDos(),
            new Pufferfish(),
            new Turtles());

    static Technique find(String id) {
        for (Technique t : ALL) {
            if (t.id().equals(id)) return t;
        }
        return null;
    }
}
