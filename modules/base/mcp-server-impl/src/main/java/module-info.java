import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2026-08-03
 */
@NullMarked
@SuppressWarnings("module")
module consulo.mcp.server.impl {
    requires transitive consulo.mcp.server.api;
    requires consulo.builtin.web.server.api;
    requires consulo.util.lang;
    requires consulo.ai.api;
    requires consulo.configurable.api;
    requires consulo.component.store.api;
    requires consulo.ui.api;
    requires consulo.credential.storage.api;
    requires consulo.module.content.api;
    requires consulo.project.ui.api;

    exports consulo.mcpServer.impl.internal to consulo.it, consulo.lsp.ide.impl;
    exports consulo.mcpServer.impl.internal.setting to consulo.it;
    exports consulo.mcpServer.impl.internal.stream to consulo.it, consulo.lsp.ide.impl;

    opens consulo.mcpServer.impl.internal.setting to consulo.util.xml.serializer;
}
