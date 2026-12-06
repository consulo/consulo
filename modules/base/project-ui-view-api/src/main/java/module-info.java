/**
 * @author VISTALL
 * @since 2022-04-02
 */
@SuppressWarnings("module")
module consulo.project.ui.view.api {
    // TODO remove this dependency in future
    requires java.desktop;

    requires transitive consulo.project.api;
    requires transitive consulo.ui.ex.awt.api;
    requires transitive consulo.virtual.file.status.api;
    requires transitive consulo.language.api;
    requires transitive consulo.file.editor.api;
    requires transitive consulo.language.editor.api;
    requires transitive consulo.language.editor.ui.api;
    requires transitive consulo.bookmark.api;

    exports consulo.project.ui.view;
    exports consulo.project.ui.view.tree;
    exports consulo.project.ui.view.tree.smartTree;
    exports consulo.project.ui.view.commander;
    exports consulo.project.ui.view.localize;

    exports consulo.project.ui.view.internal to
        consulo.ide.impl,
        consulo.compiler.impl,
        consulo.bookmark.ui.view.api,
        consulo.project.ui.view.impl;

    exports consulo.project.ui.view.internal.node to
        consulo.bookmark.ui.view.api,
        consulo.ide.impl;
}