import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2022-01-28
 */
@NullMarked
@SuppressWarnings("module")
module consulo.index.io {
    requires transitive consulo.annotation;
    requires transitive consulo.util.collection;
    requires transitive consulo.util.collection.primitive;
    requires transitive consulo.util.io;
    requires consulo.util.concurrent;

    requires static org.lz4.java;

    requires org.slf4j;

    requires consulo.container.api;

    exports consulo.index.io;
    exports consulo.index.io.data;
    exports consulo.index.io.storage;
    exports consulo.index.io.forward;
    exports consulo.index.io.stats;

    exports consulo.index.io.internal to
        consulo.application.impl,
        consulo.language.index.impl,
        consulo.ide.impl,
        consulo.project.ui.impl;

    uses consulo.index.io.internal.LowMemoryWatcherInternal;
}