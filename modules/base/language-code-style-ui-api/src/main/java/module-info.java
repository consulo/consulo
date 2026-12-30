/**
 * @author VISTALL
 * @since 2022-07-21
 */
@SuppressWarnings("module")
module consulo.language.code.style.ui.api {
    requires transitive consulo.language.code.style.api;
    requires transitive consulo.language.editor.api;
    requires transitive consulo.code.editor.api;
    requires transitive consulo.ui.ex.api;

    exports consulo.language.codeStyle.ui.setting;

    exports consulo.language.codeStyle.ui.internal to consulo.ide.impl, consulo.language.code.style.impl;
}
