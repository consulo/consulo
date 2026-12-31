/**
 * @author VISTALL
 * @since 2025-07-19
 */
module consulo.bookmark.impl {
    requires consulo.bookmark.api;

    requires consulo.document.impl;
    requires consulo.file.editor.api;
    requires consulo.language.api;
    requires consulo.language.editor.api;
    requires consulo.usage.api;

    opens consulo.bookmark.impl.internal.state to consulo.util.xml.serializer;
}
