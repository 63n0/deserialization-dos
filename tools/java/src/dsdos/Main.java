package dsdos;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Command line of the Java payload generator. See tools/SPEC.md.
 *
 *   list [--json]
 *   describe <id> [--json]
 *   generate <id> --out <path> [--param k=v ...] [--encoding raw|base64|hex]
 *   test <id> [--param k=v ...] [--in <path>] [--timeout <seconds>] [--memory <size>]
 */
public final class Main {
    static final int EXIT_OK = 0;
    static final int EXIT_INTERNAL = 1;
    static final int EXIT_USAGE = 2;
    static final int EXIT_UNKNOWN_TECHNIQUE = 3;

    private static final Pattern MEMORY = Pattern.compile("[1-9][0-9]*[kKmMgG]?");

    private Main() {}

    /** Thrown for usage errors; carries the exit code. */
    static final class Failure extends Exception {
        private static final long serialVersionUID = 1L;

        final int code;

        Failure(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    public static void main(String[] args) {
        int code;
        try {
            code = run(args);
        } catch (Failure f) {
            System.err.println("dsdos: " + f.getMessage());
            if (f.code == EXIT_USAGE) System.err.println(usage());
            code = f.code;
        } catch (Exception e) {
            System.err.println("dsdos: internal error: " + e);
            code = EXIT_INTERNAL;
        }
        System.exit(code);
    }

    static String usage() {
        return "usage: dsdos-java list [--json]\n"
                + "       dsdos-java describe <id> [--json]\n"
                + "       dsdos-java generate <id> --out <path> [--param k=v ...] [--encoding raw|base64|hex]\n"
                + "       dsdos-java test <id> [--param k=v ...] [--in <path>] [--timeout <seconds>] [--memory <size>]";
    }

    /** Parsed command line: subcommand, positional arguments and options. */
    static final class Args {
        String command;
        final List<String> positional = new ArrayList<String>();
        final List<String> params = new ArrayList<String>();
        final Map<String, String> options = new LinkedHashMap<String, String>();
        boolean json;
    }

    static Args parse(String[] argv) throws Failure {
        if (argv.length == 0) throw new Failure(EXIT_USAGE, "missing subcommand");
        Args a = new Args();
        a.command = argv[0];
        for (int i = 1; i < argv.length; i++) {
            String s = argv[i];
            if (s.equals("--json")) {
                a.json = true;
            } else if (s.equals("--param") || s.equals("--out") || s.equals("--in")
                    || s.equals("--encoding") || s.equals("--timeout") || s.equals("--memory")) {
                if (i + 1 >= argv.length) throw new Failure(EXIT_USAGE, s + " needs a value");
                String v = argv[++i];
                if (s.equals("--param")) a.params.add(v);
                else a.options.put(s, v);
            } else if (s.startsWith("--")) {
                throw new Failure(EXIT_USAGE, "unknown option " + s);
            } else {
                a.positional.add(s);
            }
        }
        return a;
    }

    static int run(String[] argv) throws Exception {
        Args a = parse(argv);
        if (a.command.equals("list")) return list(a);
        if (a.command.equals("describe")) return describe(a);
        if (a.command.equals("generate")) return generate(a);
        if (a.command.equals("test")) return test(a);
        if (a.command.equals("help") || a.command.equals("--help") || a.command.equals("-h")) {
            System.out.println(usage());
            return EXIT_OK;
        }
        throw new Failure(EXIT_USAGE, "unknown subcommand " + a.command);
    }

    static void allow(Args a, String... allowed) throws Failure {
        for (String k : a.options.keySet()) {
            boolean ok = false;
            for (String x : allowed) ok |= x.equals(k);
            if (!ok) throw new Failure(EXIT_USAGE, k + " is not valid for " + a.command);
        }
        if (!a.params.isEmpty()) {
            boolean ok = false;
            for (String x : allowed) ok |= x.equals("--param");
            if (!ok) throw new Failure(EXIT_USAGE, "--param is not valid for " + a.command);
        }
    }

    static Technique technique(Args a) throws Failure {
        if (a.positional.size() != 1) throw new Failure(EXIT_USAGE, a.command + " needs exactly one technique id");
        Technique t = Techniques.find(a.positional.get(0));
        if (t == null) throw new Failure(EXIT_UNKNOWN_TECHNIQUE, "unknown technique " + a.positional.get(0));
        return t;
    }

    static Map<String, Long> params(Technique t, List<String> raw) throws Failure {
        Map<String, Long> values = new LinkedHashMap<String, Long>();
        for (Param p : t.params()) values.put(p.name, p.defaultValue);
        for (String kv : raw) {
            int eq = kv.indexOf('=');
            if (eq <= 0) throw new Failure(EXIT_USAGE, "--param expects key=value, got " + kv);
            String key = kv.substring(0, eq);
            String value = kv.substring(eq + 1);
            Param p = null;
            for (Param x : t.params()) if (x.name.equals(key)) p = x;
            if (p == null) throw new Failure(EXIT_USAGE, "unknown parameter " + key + " for " + t.id());
            long n;
            try {
                n = Long.parseLong(value);
            } catch (NumberFormatException e) {
                throw new Failure(EXIT_USAGE, "parameter " + key + " must be an integer");
            }
            if (n < p.min || n > p.max) {
                throw new Failure(EXIT_USAGE, "parameter " + key + " must be between " + p.min + " and " + p.max);
            }
            values.put(key, n);
        }
        return values;
    }

    static int list(Args a) throws Failure {
        allow(a);
        if (!a.positional.isEmpty()) throw new Failure(EXIT_USAGE, "list takes no arguments");
        if (a.json) {
            List<Object> items = new ArrayList<Object>();
            for (Technique t : Techniques.ALL) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("id", t.id());
                m.put("summary", t.summary());
                m.put("doc", t.doc());
                items.add(m);
            }
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("runtime", "java");
            out.put("techniques", items);
            System.out.println(Json.write(out));
        } else {
            for (Technique t : Techniques.ALL) System.out.println(t.id() + "\t" + t.summary());
        }
        return EXIT_OK;
    }

    static int describe(Args a) throws Failure {
        allow(a);
        Technique t = technique(a);
        if (a.json) {
            List<Object> ps = new ArrayList<Object>();
            for (Param p : t.params()) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("name", p.name);
                m.put("type", p.type);
                m.put("default", p.defaultValue);
                m.put("min", p.min);
                m.put("max", p.max);
                m.put("description", p.description);
                ps.add(m);
            }
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("id", t.id());
            out.put("summary", t.summary());
            out.put("doc", t.doc());
            out.put("params", ps);
            System.out.println(Json.write(out));
        } else {
            System.out.println(t.id());
            System.out.println("  " + t.summary());
            System.out.println("  document: " + t.doc());
            System.out.println("  parameters:");
            for (Param p : t.params()) {
                System.out.println("    " + p.name + " (" + p.type + ", default " + p.defaultValue
                        + ", " + p.min + ".." + p.max + "): " + p.description);
            }
        }
        return EXIT_OK;
    }

    static int generate(Args a) throws Exception {
        allow(a, "--out", "--param", "--encoding");
        Technique t = technique(a);
        String out = a.options.get("--out");
        if (out == null) throw new Failure(EXIT_USAGE, "generate needs --out <path> (or --out - for standard output)");
        String encoding = a.options.containsKey("--encoding") ? a.options.get("--encoding") : "raw";
        byte[] payload = t.generate(params(t, a.params));
        byte[] bytes;
        if (encoding.equals("raw")) {
            bytes = payload;
        } else if (encoding.equals("base64")) {
            bytes = (Base64.getEncoder().encodeToString(payload) + "\n").getBytes(StandardCharsets.US_ASCII);
        } else if (encoding.equals("hex")) {
            StringBuilder sb = new StringBuilder(payload.length * 2 + 1);
            for (byte b : payload) sb.append(String.format("%02x", b & 0xff));
            bytes = sb.append('\n').toString().getBytes(StandardCharsets.US_ASCII);
        } else {
            throw new Failure(EXIT_USAGE, "--encoding must be raw, base64 or hex");
        }
        if (out.equals("-")) {
            System.out.write(bytes);
            System.out.flush();
        } else {
            OutputStream os;
            try {
                os = new FileOutputStream(out);
            } catch (IOException e) {
                throw new Failure(EXIT_INTERNAL, "cannot write " + out + ": " + e.getMessage()
                        + " (when running the image directly, add --user \"$(id -u):$(id -g)\")");
            }
            try {
                os.write(bytes);
            } finally {
                os.close();
            }
        }
        return EXIT_OK;
    }

    static int test(Args a) throws Exception {
        allow(a, "--param", "--in", "--timeout", "--memory");
        Technique t = technique(a);
        Map<String, Long> params = params(t, a.params);
        long timeout = 30;
        if (a.options.containsKey("--timeout")) {
            try {
                timeout = Long.parseLong(a.options.get("--timeout"));
            } catch (NumberFormatException e) {
                throw new Failure(EXIT_USAGE, "--timeout must be a number of seconds");
            }
            if (timeout < 1) throw new Failure(EXIT_USAGE, "--timeout must be at least 1");
        }
        String memory = a.options.containsKey("--memory") ? a.options.get("--memory") : "512m";
        if (!MEMORY.matcher(memory).matches()) throw new Failure(EXIT_USAGE, "--memory must look like 256m or 1g");

        File payload;
        boolean temporary;
        if (a.options.containsKey("--in")) {
            if (!a.params.isEmpty()) throw new Failure(EXIT_USAGE, "--param cannot be combined with --in");
            payload = new File(a.options.get("--in"));
            if (!payload.isFile()) throw new Failure(EXIT_USAGE, "no such file: " + payload);
            temporary = false;
        } else {
            payload = File.createTempFile("dsdos-", ".bin");
            Files.write(payload.toPath(), t.generate(params));
            temporary = true;
        }

        try {
            Map<String, Object> result = runChild(payload, timeout, memory);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("id", t.id());
            out.put("params", a.options.containsKey("--in") ? null : new LinkedHashMap<String, Object>(params));
            out.put("payload_bytes", payload.length());
            out.put("outcome", result.get("outcome"));
            out.put("exception", result.get("exception"));
            out.put("elapsed_ms", result.get("elapsed_ms"));
            out.put("peak_memory_bytes", result.get("peak_memory_bytes"));
            Map<String, Object> limits = new LinkedHashMap<String, Object>();
            limits.put("timeout_s", timeout);
            limits.put("memory", memory);
            out.put("limits", limits);
            Map<String, Object> runtime = new LinkedHashMap<String, Object>();
            runtime.put("name", System.getProperty("java.runtime.name"));
            runtime.put("version", System.getProperty("java.runtime.version"));
            out.put("runtime", runtime);
            Map<String, Object> library = new LinkedHashMap<String, Object>();
            library.put("name", "jdk");
            library.put("version", System.getProperty("java.version"));
            out.put("library", library);
            System.out.println(Json.write(out));
        } finally {
            if (temporary && !payload.delete()) payload.deleteOnExit();
        }
        return EXIT_OK;
    }

    /**
     * Deserializes the payload in a child JVM limited to `memory` of heap, kills it after
     * `timeout` seconds, and samples its peak resident memory from /proc while it runs.
     */
    static Map<String, Object> runChild(File payload, long timeout, String memory) throws Exception {
        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        List<String> cmd = new ArrayList<String>();
        cmd.add(java);
        cmd.add("-Xmx" + memory);
        cmd.add("-cp");
        cmd.add(System.getProperty("java.class.path"));
        cmd.add(Child.class.getName());
        cmd.add(payload.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);

        long start = System.nanoTime();
        Process p = pb.start();
        StdoutReader reader = new StdoutReader(p.getInputStream());
        reader.start();
        long pid = pid(p);
        long peak = -1;
        long deadline = start + TimeUnit.SECONDS.toNanos(timeout);
        boolean timedOut = false;
        while (true) {
            peak = Math.max(peak, vmHwm(pid));
            if (p.waitFor(50, TimeUnit.MILLISECONDS)) break;
            if (System.nanoTime() >= deadline) {
                timedOut = true;
                p.destroyForcibly();
                p.waitFor();
                break;
            }
        }
        long wall = (System.nanoTime() - start) / 1000000L;
        reader.join(5000);

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("peak_memory_bytes", peak < 0 ? null : peak);
        if (timedOut) {
            result.put("outcome", "timeout");
            result.put("exception", null);
            result.put("elapsed_ms", wall);
            return result;
        }
        String line = reader.line;
        if (line != null && line.contains("\"outcome\"")) {
            result.put("outcome", field(line, "outcome"));
            String exception = field(line, "exception");
            result.put("exception", exception);
            String elapsed = line.replaceAll(".*\"elapsed_ms\":([0-9]+).*", "$1");
            result.put("elapsed_ms", Long.parseLong(elapsed));
            return result;
        }
        // The child died without reporting: killed by the kernel (OOM killer) or crashed.
        int exit = p.exitValue();
        if (exit == 137 || exit == 128 + 9) {
            result.put("outcome", "oom-killed");
            result.put("exception", null);
            result.put("elapsed_ms", wall);
            return result;
        }
        throw new IOException("child JVM exited with code " + exit + " without a result");
    }

    /** Extracts a string field ("key":"value" or "key":null) from the child's one-line JSON. */
    static String field(String json, String key) {
        String marker = "\"" + key + "\":";
        int i = json.indexOf(marker);
        if (i < 0) return null;
        int j = i + marker.length();
        if (json.startsWith("null", j)) return null;
        int end = json.indexOf('"', j + 1);
        return json.substring(j + 1, end);
    }

    /** Process id of the child: Process.pid() on Java 9+, the private field on Java 8. */
    static long pid(Process p) {
        try {
            Method m = Process.class.getMethod("pid");
            return (Long) m.invoke(p);
        } catch (Exception ignored) {
            // Java 8
        }
        try {
            Field f = p.getClass().getDeclaredField("pid");
            f.setAccessible(true);
            return f.getInt(p);
        } catch (Exception e) {
            return -1;
        }
    }

    /** Peak resident set size (VmHWM) of a Linux process in bytes, or -1 if unavailable. */
    static long vmHwm(long pid) {
        if (pid <= 0) return -1;
        try {
            for (String l : Files.readAllLines(new File("/proc/" + pid + "/status").toPath(), StandardCharsets.US_ASCII)) {
                if (l.startsWith("VmHWM:")) {
                    return Long.parseLong(l.replaceAll("[^0-9]", "")) * 1024L;
                }
            }
        } catch (Exception ignored) {
            // process gone or not on Linux
        }
        return -1;
    }

    /** Collects the child's standard output (one JSON line). */
    static final class StdoutReader extends Thread {
        private final InputStream in;
        volatile String line;

        StdoutReader(InputStream in) {
            this.in = in;
            setDaemon(true);
        }

        @Override
        public void run() {
            try {
                BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                String l;
                while ((l = r.readLine()) != null) {
                    if (l.startsWith("{")) line = l;
                }
            } catch (IOException ignored) {
                // child killed
            }
        }
    }
}
