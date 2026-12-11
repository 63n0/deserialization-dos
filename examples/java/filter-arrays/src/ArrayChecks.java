import java.io.*;
import java.util.*;

// Deserializes small collections under class patterns and prints, for every
// class and array that the filter is asked about, the status it returned.
public class ArrayChecks {
    static byte[] ser(Object o) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(b)) { out.writeObject(o); }
        return b.toByteArray();
    }
    static void run(String name, Object o, String pattern) throws Exception {
        byte[] data = ser(o);
        List<String> calls = new ArrayList<>();
        ObjectInputFilter pf = ObjectInputFilter.Config.createFilter(pattern);
        ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(data));
        in.setObjectInputFilter(info -> {
            ObjectInputFilter.Status s = pf.checkInput(info);
            if (info.serialClass() != null) calls.add(info.serialClass().getName() + (info.arrayLength() >= 0 ? "[len " + info.arrayLength() + "]" : "") + "=" + s);
            return s;
        });
        String result;
        try { in.readObject(); result = "OK"; } catch (InvalidClassException e) { result = "REJECTED"; }
        System.out.printf("%-28s %-45s %-8s %s%n", name, pattern, result, calls);
    }
    public static void main(String[] a) throws Exception {
        ArrayList<Object> nested = new ArrayList<>(); nested.add(new ArrayList<>());
        run("empty ArrayList", new ArrayList<>(), "java.util.ArrayList;!*");
        run("ArrayList{ArrayList{}}", nested, "java.util.ArrayList;!*");
        run("ArrayList{ArrayList{}}", nested, "java.util.ArrayList;java.lang.Object;!*");
        run("empty HashSet", new HashSet<>(), "java.util.HashSet;!*");
        run("empty HashSet", new HashSet<>(), "java.util.HashSet;java.util.Map$Entry;!*");
        run("ArrayList{ArrayList{}}", nested, "java.util.ArrayList");
        run("HashSet{\"x\"}", new HashSet<>(List.of("x")), "java.util.HashSet;java.util.Map$Entry;!*");
    }
}
