package dsdos;

import java.io.BufferedInputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runs in the child JVM started by `test`: deserializes one payload with
 * java.io.ObjectInputStream and prints one JSON line with the outcome.
 * The parent enforces the time limit; the memory limit is the child's -Xmx.
 */
public final class Child {
    private Child() {}

    public static void main(String[] args) {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        long start = System.nanoTime();
        try {
            InputStream in = new BufferedInputStream(new FileInputStream(args[0]));
            try {
                new ObjectInputStream(in).readObject();
            } finally {
                in.close();
            }
            result.put("outcome", "completed");
            result.put("exception", null);
        } catch (Throwable t) {
            result.put("outcome", "exception");
            result.put("exception", t.getClass().getName());
        }
        result.put("elapsed_ms", (System.nanoTime() - start) / 1000000L);
        System.out.println(Json.write(result));
        System.out.flush();
        System.exit(0);
    }
}
