/**
 * @author VISTALL
 * @since 2025-06-30
 */
module consulo.execution.coverage.impl {
    requires consulo.execution.coverage.api;
    requires consulo.version.control.system.api;
    
    requires it.unimi.dsi.fastutil;

    opens consulo.execution.coverage.impl.internal to consulo.util.xml.serializer;
}