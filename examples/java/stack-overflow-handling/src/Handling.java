import java.io.*;
import java.util.*;
import java.util.concurrent.*;

// Deserializes the payload of java/jdk/turtles (a HashSet that holds an ArrayList
// that contains itself) in the ways an application commonly does, and prints what
// each way does with the StackOverflowError. See README.md.
public class Handling {
    static byte[] turtles() throws IOException {
        List<Object> self = new ArrayList<Object>();
        Set<Object> root = new HashSet<Object>();
        root.add(self);   // while self is still empty
        self.add(self);
        return serialize(root);
    }

    static byte[] control() throws IOException {
        Set<Object> root = new HashSet<Object>();
        root.add(new ArrayList<Object>());
        return serialize(root);
    }

    static byte[] serialize(Object o) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ObjectOutputStream out = new ObjectOutputStream(bytes);
        out.writeObject(o);
        out.close();
        return bytes.toByteArray();
    }

    static Object deserialize(byte[] data) throws IOException, ClassNotFoundException {
        return new ObjectInputStream(new ByteArrayInputStream(data)).readObject();
    }

    // The checked exceptions of readObject, as an application handles them.
    static String catchingCheckedExceptions(byte[] data) {
        try {
            deserialize(data);
            return "completed";
        } catch (IOException e) {
            return "caught " + e.getClass().getName();
        } catch (ClassNotFoundException e) {
            return "caught " + e.getClass().getName();
        }
    }

    static String catchingException(byte[] data) {
        try {
            deserialize(data);
            return "completed";
        } catch (Exception e) {
            return "caught " + e.getClass().getName();
        }
    }

    // Two HashMaps with equal hash codes in a LinkedHashMap: when the second is put back, HashMap
    // compares the keys with equals(), and XString.equals() calls toString() on the ArrayDeque
    // that the other map holds under the same key. "yy" and "zZ" have the same hash code. The
    // XString is created by reflection because its package isn't exported (see the Dockerfile).
    @SuppressWarnings({"unchecked", "rawtypes"})
    static byte[] toStringPayload(String longString) throws Exception {
        Object xString = Class.forName("com.sun.org.apache.xpath.internal.objects.XString")
                .getConstructor(String.class).newInstance("x");
        ArrayDeque first = new ArrayDeque();
        ArrayDeque second = new ArrayDeque();
        first.add(longString);
        first.add(second);
        second.add(first);
        HashMap m1 = new HashMap();
        HashMap m2 = new HashMap();
        m1.put("yy", first);
        m1.put("zZ", xString);
        m2.put("yy", "a");
        m2.put("zZ", "b");
        Map outer = new LinkedHashMap();
        outer.put(m1, 1);
        outer.put(m2, 2);
        m2.put("yy", xString);
        m2.put("zZ", first);
        return serialize(outer);
    }

    public static void main(String[] args) throws Exception {
        final byte[] payload = turtles();
        System.out.println("java.version: " + System.getProperty("java.version"));
        System.out.println("payload: " + payload.length + " bytes");
        System.out.println("control (no cycle): " + catchingCheckedExceptions(control()));

        // 1. Which catch clauses the error passes.
        for (int i = 0; i < 2; i++) {
            try {
                System.out.println((i == 0 ? "catch (IOException | ClassNotFoundException): "
                        : "catch (Exception): ")
                        + (i == 0 ? catchingCheckedExceptions(payload) : catchingException(payload)));
            } catch (StackOverflowError e) {
                System.out.println((i == 0 ? "catch (IOException | ClassNotFoundException): "
                        : "catch (Exception): ") + "passed through, " + e.getClass().getName());
            }
        }

        // 2. The stack trace that the error carries, and its size when printed.
        try {
            deserialize(payload);
        } catch (StackOverflowError e) {
            StringWriter text = new StringWriter();
            e.printStackTrace(new PrintWriter(text));
            System.out.println("stack trace: " + e.getStackTrace().length + " frames, "
                    + text.toString().length() + " characters printed");
        }

        // 3. A thread pool: execute() lets the error end the worker, submit() keeps it in the Future.
        final Set<String> workers = Collections.synchronizedSet(new LinkedHashSet<String>());
        ThreadFactory factory = new ThreadFactory() {
            int n;
            public synchronized Thread newThread(Runnable r) {
                Thread t = new Thread(r, "worker-" + (++n));
                t.setUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                    public void uncaughtException(Thread t, Throwable e) {
                        System.out.println("uncaught in " + t.getName() + ": " + e.getClass().getName());
                    }
                });
                return t;
            }
        };
        ExecutorService pool = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(), factory);
        Runnable task = new Runnable() {
            public void run() {
                workers.add(Thread.currentThread().getName());
                catchingException(payload);
            }
        };
        for (int i = 0; i < 3; i++) pool.execute(task);
        Future<?> f = pool.submit(task);
        try {
            f.get();
        } catch (ExecutionException e) {
            System.out.println("submit(): Future.get threw ExecutionException caused by "
                    + e.getCause().getClass().getName());
        }
        pool.shutdown();
        pool.awaitTermination(10, TimeUnit.SECONDS);
        System.out.println("execute() x3 then submit() x1 ran on: " + workers);

        // 4. Catching the error at the call: the thread continues and deserializes again.
        int n = 1000;
        long start = System.nanoTime();
        for (int i = 0; i < n; i++) {
            try {
                deserialize(payload);
            } catch (StackOverflowError e) {
                // expected
            }
        }
        long ns = System.nanoTime() - start;
        System.out.println("catch (StackOverflowError) x" + n + ": " + (ns / n / 1000) + " us per payload,"
                + " then control: " + catchingCheckedExceptions(control()));

        // 5. An amplifier: an amplified subgraph before the self-reference is processed again at every
        // level of the recursion, so the error comes only after that work.
        List<Object> heavy = new ArrayList<Object>();
        Integer one = Integer.valueOf(1);
        for (int i = 0; i < 1000000; i++) heavy.add(one);
        for (int i = 0; i < 20; i++) heavy.hashCode();
        start = System.nanoTime();
        for (int i = 0; i < 100; i++) heavy.hashCode();
        long once = (System.nanoTime() - start) / 100;
        List<Object> amplifier = new ArrayList<Object>();
        Set<Object> amplifierRoot = new HashSet<Object>();
        amplifierRoot.add(amplifier);
        amplifier.add(heavy);
        amplifier.add(amplifier);
        byte[] amplified = serialize(amplifierRoot);
        start = System.nanoTime();
        String outcome;
        try {
            deserialize(amplified);
            outcome = "completed";
        } catch (StackOverflowError e) {
            outcome = "caught StackOverflowError";
        }
        long total = System.nanoTime() - start;
        System.out.println("hashCode() of a list of 1,000,000 elements: " + (once / 1000) + " us; the payload with"
                + " that list before the self-reference (" + amplified.length + " bytes): " + outcome
                + " after " + (total / 1000000) + " ms");

        // 6. A long string as the amplified subgraph. String caches its hash code, so hashCode()
        // ends in StackOverflowError as before.
        char[] chars = new char[1000000];
        Arrays.fill(chars, 'x');
        String longString = new String(chars);
        List<Object> withString = new ArrayList<Object>();
        Set<Object> withStringRoot = new HashSet<Object>();
        withStringRoot.add(withString);
        withString.add(longString);
        withString.add(withString);
        byte[] stringPayload = serialize(withStringRoot);
        start = System.nanoTime();
        try {
            deserialize(stringPayload);
            System.out.println("hashCode() payload with a string of 1,000,000 characters: completed");
        } catch (StackOverflowError e) {
            System.out.println("hashCode() payload with a string of 1,000,000 characters (" + stringPayload.length
                    + " bytes): StackOverflowError after " + ((System.nanoTime() - start) / 1000000) + " ms");
        }

        // 7. The same string under toString(), reached during deserialization through the XString
        // trampoline of java/jdk/turtles. AbstractCollection.toString() writes "(this Collection)"
        // for an element that is the collection itself, but not for a cycle through another
        // collection, so two ArrayDeques that refer to each other recurse. ArrayDeque doesn't
        // override hashCode(), so the HashMaps that hold the nodes hash without recursing.
        byte[] toStringPayload = toStringPayload(longString);
        final boolean[] stop = new boolean[1];
        final String[] other = new String[] {"no error"};
        Thread allocator = new Thread(new Runnable() {
            public void run() {
                try {
                    while (!stop[0]) {
                        byte[] block = new byte[64 * 1024];
                        block[0] = 1;
                    }
                } catch (OutOfMemoryError e) {
                    other[0] = "OutOfMemoryError";
                }
            }
        });
        allocator.start();
        start = System.nanoTime();
        String toStringOutcome;
        try {
            deserialize(toStringPayload);
            toStringOutcome = "completed";
        } catch (Throwable e) {
            toStringOutcome = e.getClass().getName();
        }
        long toStringTime = (System.nanoTime() - start) / 1000000;
        stop[0] = true;
        allocator.join();
        System.out.println("toString() payload with two ArrayDeques in a cycle, the first with that string ("
                + toStringPayload.length + " bytes): " + toStringOutcome + " after " + toStringTime
                + " ms; a thread allocating meanwhile: " + other[0]);
    }
}
