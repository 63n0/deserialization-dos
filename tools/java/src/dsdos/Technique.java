package dsdos;

import java.util.List;
import java.util.Map;

/** A payload generator for one identifier <runtime>/<serializer>/<technique>. */
interface Technique {
    String id();

    String summary();

    /** Repository path of the document describing this realization. */
    String doc();

    List<Param> params();

    /** Serialized payload for the given (validated) parameters. */
    byte[] generate(Map<String, Long> params) throws Exception;
}
