import java.io.*;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/**
 * Builds a SerialDOS graph in memory, deserializes it in a worker thread with a timeout of
 * two seconds, interrupts the worker on timeout, and reports the CPU time the worker uses
 * in the three seconds that follow. Nothing is read from or written to the network or disk.
 *
 * Usage: Sandbox [node] [depth] [thread-name]
 *   node         hashset (default), arraylist or copyonwritearraylist
 *   depth        depth of the graph of width 2 (default 40)
 *   thread-name  name of the worker (default dsdos-sandbox-1; the aspect ignores other names)
 */
public class Sandbox {
    static Collection<Object> node(String kind) {
        switch (kind) {
            case "hashset": return new HashSet<>();
            case "arraylist": return new ArrayList<>();
            case "copyonwritearraylist": return new CopyOnWriteArrayList<>();
            default: throw new IllegalArgumentException("unknown node " + kind);
        }
    }

    static byte[] payload(String kind, int depth) throws IOException {
        Set<Object> root = new HashSet<>();
        List<Collection<Object>> parents = List.of(root);
        for (int level = 0; level < depth; level++) {
            List<Collection<Object>> nodes = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Collection<Object> n = node(kind);
                if (i > 0) n.add("marker" + i);
                nodes.add(n);
            }
            for (Collection<Object> parent : parents) parent.addAll(nodes);
            parents = nodes;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ObjectOutputStream(out).writeObject(root);
        return out.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        String kind = args.length > 0 ? args[0] : "hashset";
        int depth = args.length > 1 ? Integer.parseInt(args[1]) : 40;
        String name = args.length > 2 ? args[2] : "dsdos-sandbox-1";
        byte[] data = payload(kind, depth);

        Thread[] worker = new Thread[1];
        ExecutorService pool = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            worker[0] = t;
            return t;
        });
        Future<Object> result = pool.submit(() -> new ObjectInputStream(new ByteArrayInputStream(data)).readObject());
        try {
            result.get(2, TimeUnit.SECONDS);
            System.out.println("completed within 2 s");
            return;
        } catch (TimeoutException e) {
            result.cancel(true);  // interrupts the worker
        } catch (ExecutionException e) {
            System.out.println("failed: " + e.getCause());
            return;
        }
        ThreadMXBean mx = ManagementFactory.getThreadMXBean();
        long id = worker[0].threadId();
        long before = worker[0].isAlive() ? mx.getThreadCpuTime(id) : 0;
        Thread.sleep(3000);
        long after = worker[0].isAlive() ? mx.getThreadCpuTime(id) : before;
        System.out.printf("node=%s depth=%d thread=%s: interrupted after 2 s; worker CPU in the next 3 s: %d ms%n",
            kind, depth, name, (after - before) / 1_000_000);
    }
}
