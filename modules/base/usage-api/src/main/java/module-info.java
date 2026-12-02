/**
 * @author VISTALL
 * @since 2022-03-27
 */
@SuppressWarnings("module")
module consulo.usage.api {
    // TODO remove this dependency in future
    requires java.desktop;

    requires transitive consulo.language.api;
    requires transitive consulo.language.editor.api;
    requires transitive consulo.file.editor.api;
    requires transitive consulo.project.ui.api;
    requires transitive consulo.virtual.file.status.api;

    exports consulo.usage;
    exports consulo.usage.localize;
    exports consulo.usage.rule;
    exports consulo.usage.util;

    exports consulo.usage.internal to
        consulo.ide.impl,
        consulo.usage.impl,
        consulo.execution.coverage.impl,
        consulo.language.editor.refactoring.api,
        consulo.project.ui.impl,
        consulo.language.editor.impl;
}