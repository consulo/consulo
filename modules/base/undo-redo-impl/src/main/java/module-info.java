import org.jspecify.annotations.NullMarked;

/**
 * The commands every frontend runs the same way; the undo stack on top of them is the IDE's.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@NullMarked
module consulo.undo.redo.impl {
    requires consulo.undo.redo.api;
    requires consulo.application.api;
    requires consulo.component.api;
    requires consulo.document.api;
    requires consulo.project.api;
    requires consulo.ui.api;
    requires consulo.virtual.file.system.api;
    requires consulo.localize.api;
    requires consulo.logging.api;
    requires consulo.util.lang;
    requires consulo.util.collection;
    exports consulo.undoRedo.impl.internal to
        consulo.ide.impl;
}
