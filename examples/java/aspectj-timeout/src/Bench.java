import java.io.*;
import java.util.*;

/** Times the deserialization of a SerialDOS graph of width 2 (default depth 22), five times after three warm-up runs. */
public class Bench {
    public static void main(String[] args) throws Exception {
        int depth = args.length > 0 ? Integer.parseInt(args[0]) : 22;
        byte[] data = Sandbox.payload("hashset", depth);
        StringBuilder times = new StringBuilder();
        for (int run = 0; run < 8; run++) {
            long start = System.nanoTime();
            new ObjectInputStream(new ByteArrayInputStream(data)).readObject();
            if (run >= 3) times.append((System.nanoTime() - start) / 1_000_000).append(" ms ");
        }
        System.out.println("depth " + depth + ": " + times.toString().trim());
    }
}
