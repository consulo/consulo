/**
 * @author VISTALL
 * @since 2025-06-15
 */
@SuppressWarnings("module")
module consulo.language.code.style.impl {
    requires consulo.mcp.server.api;
    requires consulo.language.code.style.api;
    requires consulo.language.code.style.ui.api;
    requires consulo.file.editor.api;

    requires consulo.language.editor.api;
    requires consulo.language.editor.ui.api;

    requires consulo.language.impl;

    requires consulo.code.editor.api;

    requires consulo.ui.ex.api;

    // TODO we need remove this
    requires java.desktop;

    // TODO remove this after all code migrated
    exports consulo.language.codeStyle.impl.internal to
        consulo.ide.impl,
        consulo.language.editor.impl;
    exports consulo.language.codeStyle.impl.internal.formatting to consulo.ide.impl;
    exports consulo.language.codeStyle.impl.internal.arrangement to consulo.ide.impl;
    exports consulo.language.codeStyle.impl.internal.service to consulo.ide.impl;
    exports consulo.language.codeStyle.impl.internal.ui to consulo.ide.impl, consulo.it;

    opens consulo.language.codeStyle.impl.internal to consulo.util.xml.serializer;
}