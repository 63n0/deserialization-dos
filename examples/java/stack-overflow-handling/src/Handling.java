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
    }
}
