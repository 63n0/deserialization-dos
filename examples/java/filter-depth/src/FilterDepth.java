import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;

/**
 * Shows how deep a serialization filter counts the payloads of
 * java/jdk/turtles, and which payloads maxdepth=1, maxdepth=2, and maxdepth=3 stop.
 * All streams are built in memory. See README.md.
 */
public class FilterDepth {
    public static void main(String[] args) throws Exception {
        // A HashSet that holds itself. When the stream adds its only element,
        // the set is still empty, so the hash code computation ends at once.
        HashSet<Object> set = new HashSet<>();
        set.add(set);
        byte[] once = serialize(set);

        // The same stream, changed to declare two elements and to list the
        // reference back to the set twice. When the stream adds the second
        // element, the set already holds itself.
        byte[] twice = addSecondBackReference(once);

        // The shape of the payload in Evil Pickles: an ArrayList that holds
        // itself, under a HashSet. The list is added while it is still empty.
        ArrayList<Object> list = new ArrayList<>();
        HashSet<Object> root = new HashSet<>();
        root.add(list);
        list.add(list);
        byte[] nested = serialize(root);

        // Ordinary data with one level of nesting: a map whose values are lists of numbers.
        HashMap<String, ArrayList<Integer>> map = new HashMap<>();
        map.put("a", new ArrayList<>(Arrays.asList(1, 2, 3)));
        byte[] ordinary = serialize(map);

        report("HashSet holding itself once", once);
        report("HashSet holding itself twice", twice);
        report("HashSet > ArrayList holding itself", nested);
        report("HashMap of String to ArrayList<Integer>", ordinary);
    }

    static void report(String name, byte[] stream) {
        System.out.printf("%s (%d bytes)%n", name, stream.length);
        long[] depth = {0};
        String none = deserialize(stream, info -> {
            depth[0] = Math.max(depth[0], info.depth());
            return ObjectInputFilter.Status.UNDECIDED;
        });
        System.out.printf("  no limit:   %s, deepest depth the filter saw: %d%n", none, depth[0]);
        for (String pattern : new String[] {"maxdepth=1", "maxdepth=2", "maxdepth=3"}) {
            String outcome = deserialize(stream, ObjectInputFilter.Config.createFilter(pattern));
            System.out.printf("  %s: %s%n", pattern, outcome);
        }
    }

    static String deserialize(byte[] stream, ObjectInputFilter filter) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(stream))) {
            in.setObjectInputFilter(filter);
            in.readObject();
            return "completed";
        } catch (InvalidClassException e) {
            return "rejected by the filter";
        } catch (StackOverflowError e) {
            return "StackOverflowError";
        } catch (Exception e) {
            return e.toString();
        }
    }

    static byte[] serialize(Object object) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(object);
        }
        return bytes.toByteArray();
    }

    /**
     * HashSet.writeObject writes a block of 12 bytes (capacity, load factor,
     * size), then the elements. This method sets the size to 2 and repeats the
     * element, which in this stream is a back-reference (TC_REFERENCE and a
     * 4-byte handle) to the set itself.
     */
    static byte[] addSecondBackReference(byte[] stream) {
        for (int i = 0; i + 1 < stream.length; i++) {
            if ((stream[i] & 0xff) == 0x77 && stream[i + 1] == 12) {
                int size = i + 2 + 8;
                int element = i + 2 + 12;
                if ((stream[element] & 0xff) != 0x71) {
                    throw new IllegalStateException("the element isn't a back-reference");
                }
                byte[] result = new byte[stream.length + 5];
                System.arraycopy(stream, 0, result, 0, element + 5);
                System.arraycopy(stream, element, result, element + 5, stream.length - element);
                result[size + 3] = 2;
                return result;
            }
        }
        throw new IllegalStateException("no block of 12 bytes");
    }
}
