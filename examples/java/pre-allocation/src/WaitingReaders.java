import java.io.*;
import java.nio.file.*;

// Deserializes the same payload in several threads, each from a pipe that
// stays open after the payload, so that every reader waits for the elements
// that the payload declares. After each thread starts, prints the heap in use.
public class WaitingReaders {
    public static void main(String[] args) throws Exception {
        byte[] payload = Files.readAllBytes(Paths.get(args[0]));
        int readers = Integer.parseInt(args[1]);
        PipedOutputStream[] pipes = new PipedOutputStream[readers];
        Thread[] threads = new Thread[readers];
        String[] results = new String[readers];
        Runtime runtime = Runtime.getRuntime();
        for (int i = 0; i < readers; i++) {
            PipedInputStream in = new PipedInputStream(1 << 16);
            pipes[i] = new PipedOutputStream(in);
            pipes[i].write(payload);
            pipes[i].flush();
            int k = i;
            threads[i] = new Thread(() -> {
                try { new ObjectInputStream(in).readObject(); results[k] = "completed"; }
                catch (Throwable t) { results[k] = t.getClass().getName(); }
            });
            threads[i].start();
            Thread.sleep(500);
            long used = (runtime.totalMemory() - runtime.freeMemory()) >> 20;
            System.out.println("reader " + i + " started, heap in use " + used + " MiB, "
                    + (results[i] == null ? "waiting for input" : "ended with " + results[i]));
        }
        for (PipedOutputStream pipe : pipes) pipe.close();
        for (Thread thread : threads) thread.join();
        for (int i = 0; i < readers; i++) System.out.println("reader " + i + " after the input closed: " + results[i]);
    }
}
