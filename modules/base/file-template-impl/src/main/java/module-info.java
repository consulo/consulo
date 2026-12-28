/**
 * @author VISTALL
 * @since 2022-03-27
 */
@SuppressWarnings("module")
module consulo.file.template.impl {
    requires transitive consulo.file.template.api;
    requires transitive consulo.language.code.style.api;
    requires consulo.application.api;
    requires consulo.code.editor.api;
    requires consulo.color.scheme.api;
    requires consulo.configurable.api;
    requires consulo.datacontext.api;
    requires consulo.ide.api;
    requires consulo.language.editor.api;
    requires consulo.language.editor.ui.api;
    requires consulo.ui.api;
    requires consulo.ui.ex.api;
    requires consulo.ui.ex.impl;
    requires consulo.virtual.file.status.api;

    requires velocity.engine.core;

    exports consulo.fileTemplate.impl.internal to consulo.ide.impl, consulo.it;
    exports consulo.fileTemplate.impl.internal.setting to consulo.ide.impl, consulo.it;
    opens consulo.fileTemplate.impl.internal to consulo.util.xml.serializer;
}