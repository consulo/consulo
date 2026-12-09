/**
 * @author VISTALL
 * @since 2025-04-10
 */
@SuppressWarnings("module")
module consulo.external.system.impl {
    // TODO remove in future
    requires java.desktop;

    requires consulo.external.system.api;
    requires consulo.version.control.system.api;
    requires consulo.compiler.api;

    requires java.rmi;
    requires consulo.util.rmi;

    requires consulo.external.system.rt;

    requires it.unimi.dsi.fastutil;

    requires consulo.lsp.server.api;
    requires consulo.mcp.server.api;

    exports consulo.externalSystem.impl.internal.service.action to consulo.component.impl;

    opens consulo.externalSystem.impl.internal.autoimport to consulo.component.impl, consulo.util.xml.serializer;
    opens consulo.externalSystem.impl.internal.autolink to consulo.component.impl, consulo.util.xml.serializer;

    opens consulo.externalSystem.impl.internal.lsp to com.google.gson;
}