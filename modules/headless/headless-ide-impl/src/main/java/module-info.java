import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
@NullMarked
@SuppressWarnings("module")
module consulo.headless.ide.impl {
    requires java.desktop;
    requires jakarta.inject;
    requires org.jdom;
    requires transitive consulo.annotation;
    requires transitive consulo.application.api;
    requires transitive consulo.application.ui.api;
    requires transitive consulo.code.editor.api;
    requires transitive consulo.code.editor.impl;
    requires transitive consulo.color.scheme.api;
    requires transitive consulo.component.api;
    requires transitive consulo.datacontext.api;
    requires transitive consulo.disposer.api;
    requires transitive consulo.document.api;
    requires transitive consulo.headless.ui.impl;
    requires transitive consulo.language.api;
    requires transitive consulo.language.editor.api;
    requires transitive consulo.language.editor.impl;
    requires transitive consulo.language.editor.ui.api;
    requires transitive consulo.localize.api;
    requires transitive consulo.project.api;
    requires transitive consulo.project.ui.api;
    requires transitive consulo.project.ui.impl;
    requires transitive consulo.ui.api;
    requires transitive consulo.ui.ex.api;
    requires transitive consulo.ui.ex.awt.api;
    requires transitive consulo.ui.ex.impl;
    requires transitive consulo.undo.redo.api;
    requires transitive consulo.util.lang;
    requires transitive consulo.virtual.file.system.api;
    requires consulo.virtual.file.system.impl;

    exports consulo.headless.ide.impl to
        consulo.it,
        consulo.lsp.ide.impl;

    exports consulo.headless.ide.impl.editor to
        consulo.it,
        consulo.lsp.ide.impl;
}
