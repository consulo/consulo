import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
@NullMarked
module consulo.util.json.rpc {
    requires static consulo.annotation;
    requires transitive com.google.gson;

    exports consulo.util.jsonRpc;

    opens consulo.util.jsonRpc to com.google.gson;
}
