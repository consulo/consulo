import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2022-02-16
 */
@NullMarked
@SuppressWarnings("module")
module consulo.undo.redo.api {
    requires transitive consulo.document.api;
    requires transitive consulo.project.api;
    requires transitive consulo.util.lang;

    exports consulo.undoRedo;
    exports consulo.undoRedo.builder;
    exports consulo.undoRedo.event;
    exports consulo.undoRedo.util;

    exports consulo.undoRedo.internal to
        consulo.ide.impl,
        consulo.language.editor.refactoring.api,
        consulo.local.history.impl,
        consulo.code.editor.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.awt.os.mac,
        consulo.undo.redo.impl;

    exports consulo.undoRedo.internal.builder to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.diff.api,
        consulo.diff.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.undo.redo.impl;
}