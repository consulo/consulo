/**
 * @author VISTALL
 * @since 2025-07-20
 */
module consulo.usage.impl {
    requires consulo.code.editor.api;
    requires consulo.datacontext.api;
    requires consulo.find.api;
    requires consulo.navigation.api;
    requires consulo.ui.ex.api;
    requires consulo.usage.api;

    exports consulo.usage.impl.internal to
        consulo.desktop.awt.ide.impl,
        consulo.ide.impl;

    opens consulo.usage.impl.internal.rule to consulo.util.xml.serializer;
}