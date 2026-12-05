import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
@NullMarked
@SuppressWarnings("module")
module consulo.lsp.server.impl {
    requires consulo.lsp.server.api;
    requires consulo.util.json.rpc;
    requires consulo.util.netty;
    requires consulo.application.api;
    requires consulo.project.api;
    requires consulo.module.api;
    requires consulo.module.content.api;
    requires consulo.code.editor.api;
    requires consulo.color.scheme.api;
    requires consulo.file.editor.api;
    requires consulo.ui.ex.api;
    requires consulo.datacontext.api;
    requires consulo.language.code.style.api;
    requires consulo.navigation.api;
    requires consulo.disposer.api;
    requires consulo.document.api;
    requires consulo.virtual.file.system.api;
    requires consulo.virtual.file.system.impl;
    requires consulo.language.api;
    requires consulo.ide.api;
    requires consulo.language.editor.api;
    requires consulo.language.editor.refactoring.api;
    requires consulo.undo.redo.api;
    requires consulo.ui.api;
    requires consulo.container.api;

    exports consulo.lsp.server.impl.internal to consulo.lsp.ide.impl;
    exports consulo.lsp.server.impl.internal.transport to consulo.lsp.ide.impl;
    exports consulo.lsp.server.impl.internal.protocol to consulo.lsp.ide.impl;
    exports consulo.lsp.server.impl.internal.document to consulo.lsp.ide.impl;

    opens consulo.lsp.server.impl.internal.protocol to com.google.gson;
}
