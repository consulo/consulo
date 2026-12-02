/**
 * @author VISTALL
 * @since 2022-07-18
 */
@SuppressWarnings("module")
module consulo.project.impl {
    // TODO remove in future
    requires java.desktop;
    requires consulo.ui.ex.awt.api;

    requires consulo.component.store.impl;
    requires consulo.application.impl;
    requires consulo.module.impl;
    requires consulo.project.ui.api;

    exports consulo.project.impl.internal to
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.language.editor.impl,
        consulo.language.index.impl,
        consulo.module.creation.impl;

    exports consulo.project.impl.internal.store to
        consulo.ide.impl,
        consulo.it;

    opens consulo.project.impl.internal to consulo.util.xml.serializer;
}