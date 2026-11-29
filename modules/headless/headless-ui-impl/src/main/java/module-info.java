import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
@NullMarked
@SuppressWarnings("module")
module consulo.headless.ui.impl {
    requires transitive consulo.ui.api;
    requires transitive consulo.ui.ex.api;
    requires transitive consulo.ui.impl;
    requires transitive consulo.project.ui.api;
    requires java.desktop;
    requires consulo.application.api;
    requires consulo.application.impl;
    requires consulo.logging.api;
    requires consulo.datacontext.api;
    requires consulo.project.ui.impl;

    exports consulo.headless.ui.impl to
        consulo.lsp.ide.impl,
        consulo.headless.ide.impl,
        consulo.it,
        consulo.lsp.ui.impl;
}
