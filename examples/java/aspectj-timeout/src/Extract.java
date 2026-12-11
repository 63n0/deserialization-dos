import java.net.URI;
import java.nio.file.*;
import java.util.stream.Stream;

/** Copies the classes of the package java.util out of the running JDK, to be woven. */
public class Extract {
    public static void main(String[] args) throws Exception {
        FileSystem jrt = FileSystems.getFileSystem(URI.create("jrt:/"));
        Path from = jrt.getPath("/modules/java.base/java/util");
        Path to = Paths.get(args[0], "java", "util");
        Files.createDirectories(to);
        try (Stream<Path> files = Files.list(from)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".class"))::iterator) {
                Files.copy(p, to.resolve(p.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
