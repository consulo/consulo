/**
 * @author VISTALL
 * @since 2025-05-31
 */
module consulo.project.ui.view.impl {
    requires consulo.project.ui.view.api;
    requires consulo.language.impl;

    opens consulo.project.ui.view.impl.internal.nesting to consulo.util.xml.serializer;
    opens consulo.project.ui.view.impl.internal to consulo.util.xml.serializer;
}