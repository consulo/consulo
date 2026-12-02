/**
 * @author VISTALL
 * @since 2024-07-24
 */
@SuppressWarnings("module")
module consulo.project.ui.impl {
    requires transitive consulo.project.ui.api;
    requires consulo.ui.impl;
    
    requires consulo.undo.redo.api;
    requires consulo.ide.api;
    requires consulo.file.editor.api;
    requires consulo.module.content.api;
    requires consulo.external.service.api;
    requires consulo.ui.ex.impl;
    
    exports consulo.project.ui.impl.internal to
        consulo.version.control.system.impl,
        consulo.ide.impl,
        consulo.it;

    exports consulo.project.ui.impl.internal.wm to
        consulo.ide.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.headless.ui.impl,
        consulo.headless.ide.impl,
        consulo.it,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.project.ui.impl.internal.wm.statusBar to
        consulo.ide.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.qt.ide.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide;

    exports consulo.project.ui.impl.internal.notification to
        consulo.ide.impl,
        consulo.desktop.awt.ide.impl;

    opens consulo.project.ui.impl.internal.wm.statusBar to
        consulo.util.xml.serializer,
        consulo.component.impl;

    opens consulo.project.ui.impl.internal.wm to
        consulo.util.xml.serializer,
        consulo.component.impl;

    exports consulo.project.ui.impl.internal.action to consulo.ide.impl;

    exports consulo.project.ui.impl.internal.wm.action to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ide.impl,
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide;
    exports consulo.project.ui.impl.internal.progress to
        consulo.ide.impl;
    exports consulo.project.ui.impl.internal.data to
        consulo.desktop.awt.ide.impl,
        consulo.ide.impl,
        consulo.language.editor.impl;
    exports consulo.project.ui.impl.internal.content to
        consulo.ide.impl;

    // TODO remove in future
    requires java.desktop;
    requires consulo.ui.ex.awt.api;
    requires consulo.language.editor.api;
}