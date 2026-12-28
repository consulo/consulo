/**
 * @author VISTALL
 * @since 2025-01-12
 */
@SuppressWarnings("module")
module consulo.language.inject.advanced.api {
    requires transitive consulo.language.api;
    requires transitive consulo.language.editor.api;
    requires transitive consulo.language.editor.ui.api;

    requires consulo.undo.redo.api;

    exports consulo.language.inject.advanced;
    exports consulo.language.inject.advanced.localize;
    exports consulo.language.inject.advanced.pattern;
    exports consulo.language.inject.advanced.ui;

    exports consulo.language.inject.advanced.internal to consulo.language.inject.advanced.impl;
}