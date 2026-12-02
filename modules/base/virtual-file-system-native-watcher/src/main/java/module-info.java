import org.jspecify.annotations.NullMarked;

/**
 * The native watcher of the local file system - the external fsnotifier process. The IDE frontends ship it; the LSP
 * server has the client watch the files instead.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@NullMarked
module consulo.virtual.file.system.nativeWatcher {
    requires consulo.virtual.file.system.api;
    requires consulo.virtual.file.system.impl;
    requires consulo.process.api;
    requires consulo.application.api;
    requires consulo.component.api;
    requires consulo.platform.api;
    requires consulo.localize.api;
    requires consulo.logging.api;
    requires consulo.util.lang;
    requires consulo.util.io;
    requires consulo.util.collection;
    requires consulo.util.dataholder;
}
