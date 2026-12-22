import java.io.*;
import java.util.Arrays;

// Compares, under the filter maxarray=1000, a class that allocates an array of
// the length its stream declares with one that grows its storage as elements
// arrive, and with one that is written through a serialization proxy holding
// an Object[]. Every stream is built in memory.
public class ProxyChecks {
    static final String FILTER = "maxarray=1000";

    // Writes its length and its elements, and allocates the array for the length it reads.
    static final class EagerBag implements Serializable {
        private static final long serialVersionUID = 1L;
        private transient Object[] elements;

        EagerBag(Object... elements) { this.elements = elements.clone(); }

        private void writeObject(ObjectOutputStream out) throws IOException {
            out.defaultWriteObject();
            out.writeInt(elements.length);
            for (Object e : elements) out.writeObject(e);
        }

        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            int length = in.readInt();
            elements = new Object[length];          // the filter isn't asked about this array
            for (int i = 0; i < length; i++) elements[i] = in.readObject();
        }
    }

    // Reads the same form as EagerBag, but grows its storage as the elements arrive.
    static final class GrowingBag implements Serializable {
        private static final long serialVersionUID = 1L;
        private transient Object[] elements;

        GrowingBag(Object... elements) { this.elements = elements.clone(); }

        private void writeObject(ObjectOutputStream out) throws IOException {
            out.defaultWriteObject();
            out.writeInt(elements.length);
            for (Object e : elements) out.writeObject(e);
        }

        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            int length = in.readInt();
            if (length < 0) throw new InvalidObjectException("negative length");
            java.util.ArrayList<Object> read = new java.util.ArrayList<>(Math.min(length, 1024));
            for (int i = 0; i < length; i++) read.add(in.readObject());
            elements = read.toArray();
        }
    }

    // Is written as a Proxy, whose Object[] field is an array in the stream.
    static final class ProxiedBag implements Serializable {
        private static final long serialVersionUID = 1L;
        private final transient Object[] elements;

        ProxiedBag(Object... elements) { this.elements = elements.clone(); }

        private Object writeReplace() { return new Proxy(elements); }

        private void readObject(ObjectInputStream in) throws InvalidObjectException {
            throw new InvalidObjectException("proxy required");
        }

        int size() { return elements.length; }
    }

    static final class Proxy implements Serializable {
        private static final long serialVersionUID = 1L;
        private final Object[] elements;

        Proxy(Object[] elements) { this.elements = elements.clone(); }

        private Object readResolve() { return new ProxiedBag(elements); }
    }

    public static void main(String[] args) throws Exception {
        int declared = Integer.parseInt(args.length > 0 ? args[0] : "100000000");

        Object bag = read(serialize(new ProxiedBag("a", "b", "c")));
        System.out.println("ProxiedBag of 3 elements: " + (bag instanceof ProxiedBag ? "read, size " + ((ProxiedBag) bag).size() : bag));

        report("Proxy declaring " + declared, declare(serialize(new ProxiedBag("a")), arrayLength(), declared));
        report("EagerBag declaring " + declared, declare(serialize(new EagerBag("a")), blockDataLength(), declared));
        report("GrowingBag declaring " + declared, declare(serialize(new GrowingBag("a")), blockDataLength(), declared));
        report("ProxiedBag without the proxy", direct(ProxiedBag.class));
    }

    static byte[] serialize(Object o) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(b)) { out.writeObject(o); }
        return b.toByteArray();
    }

    static Object read(byte[] data) {
        try {
            ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(data));
            in.setObjectInputFilter(ObjectInputFilter.Config.createFilter(FILTER));
            return in.readObject();
        } catch (Throwable e) {
            return e.getClass().getName() + ": " + e.getMessage();
        }
    }

    static void report(String what, byte[] data) {
        System.out.println(what + " (" + data.length + " bytes): " + read(data));
    }

    // The length of an array of one element: an int 1 followed by TC_STRING "a".
    static byte[] arrayLength() { return new byte[] {0, 0, 0, 1, 0x74, 0, 1, 'a'}; }

    // Block data of 4 bytes holding the int 1, followed by TC_STRING "a".
    static byte[] blockDataLength() { return new byte[] {0x77, 4, 0, 0, 0, 1, 0x74, 0, 1, 'a'}; }

    // Replaces the int 1 that starts or follows `pattern` with `declared`.
    static byte[] declare(byte[] data, byte[] pattern, int declared) {
        int offset = pattern[0] == 0x77 ? 2 : 0;
        for (int i = 0; i + pattern.length <= data.length; i++) {
            if (Arrays.equals(Arrays.copyOfRange(data, i, i + pattern.length), pattern)) {
                for (int k = 0; k < 4; k++) data[i + offset + k] = (byte) (declared >>> (24 - 8 * k));
                return data;
            }
        }
        throw new IllegalStateException("length not found");
    }

    // An object of the class itself, with no fields, as a stream can name it without the proxy.
    static byte[] direct(Class<?> type) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(b);
        out.writeShort(ObjectStreamConstants.STREAM_MAGIC);
        out.writeShort(ObjectStreamConstants.STREAM_VERSION);
        out.writeByte(ObjectStreamConstants.TC_OBJECT);
        out.writeByte(ObjectStreamConstants.TC_CLASSDESC);
        out.writeUTF(type.getName());
        out.writeLong(ObjectStreamClass.lookup(type).getSerialVersionUID());
        out.writeByte(ObjectStreamConstants.SC_SERIALIZABLE);
        out.writeShort(0);
        out.writeByte(ObjectStreamConstants.TC_ENDBLOCKDATA);
        out.writeByte(ObjectStreamConstants.TC_NULL);
        return b.toByteArray();
    }
}
