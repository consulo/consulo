import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
@NullMarked
@SuppressWarnings("module")
module consulo.lsp.ui.impl {
    requires transitive consulo.headless.ui.impl;
    requires transitive consulo.application.impl;
    requires transitive consulo.ui.api;
    requires consulo.ui.ex.api;
    requires consulo.ui.impl;
    requires consulo.logging.api;
    requires com.github.weisj.jsvg;
    requires java.desktop;

    exports consulo.lsp.ui.impl.internal to
        consulo.lsp.ide.impl,
        consulo.lsp.server.impl;

    provides consulo.ui.internal.UIInternal with consulo.lsp.ui.impl.internal.LspUIInternal;
    provides consulo.ui.ex.awtUnsafe.internal.TargetAWTFacade with consulo.lsp.ui.impl.internal.LspTargetAWTFacade;
}
