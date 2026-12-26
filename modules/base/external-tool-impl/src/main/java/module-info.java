/**
 * @author VISTALL
 * @since 2025-09-07
 */
@SuppressWarnings("module")
module consulo.external.tool.impl {
    requires consulo.execution.api;
    requires consulo.ide.api;
    requires consulo.version.control.system.api;

    requires consulo.file.chooser.api;

    opens consulo.externalTool.impl.internal to consulo.util.xml.serializer;
}