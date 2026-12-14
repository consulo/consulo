import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2022-02-19
 */
@NullMarked
@SuppressWarnings("module")
module consulo.file.editor.api {
    // TODO obsolete dep
    requires java.desktop;

    requires transitive consulo.application.api;
    requires transitive consulo.project.api;
    requires transitive consulo.virtual.file.system.api;
    requires transitive consulo.code.editor.api;
    requires transitive consulo.navigation.api;
    requires transitive consulo.application.content.api;
    requires transitive consulo.project.ui.api;

    exports consulo.fileEditor;
    exports consulo.fileEditor.action;
    exports consulo.fileEditor.event;
    exports consulo.fileEditor.highlight;
    exports consulo.fileEditor.text;
    exports consulo.fileEditor.structureView;
    exports consulo.fileEditor.structureView.tree;
    exports consulo.fileEditor.structureView.event;
    exports consulo.fileEditor.statusBar;
    exports consulo.fileEditor.history;
    exports consulo.fileEditor.localize;
    exports consulo.fileEditor.util;

    exports consulo.fileEditor.internal to
        consulo.diff.impl,
        consulo.configuration.editor.api,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.execution.coverage.impl,
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.language.editor.impl,
        consulo.proxy,
        consulo.version.control.system.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl,
        consulo.welcome.screen.impl,
        consulo.project.ui.impl;

    exports consulo.fileEditor.internal.largeFileEditor to
        consulo.file.editor.impl,
        consulo.ide.impl;
}