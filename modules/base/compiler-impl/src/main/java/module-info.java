/**
 * @author VISTALL
 * @since 2022-08-08
 */
@SuppressWarnings("module")
module consulo.compiler.impl {
    requires consulo.mcp.server.api;
    requires consulo.lsp.server.api;
    requires transitive consulo.compiler.api;
    requires transitive consulo.compiler.artifact.api;
    requires transitive consulo.project.ui.api;
    requires transitive consulo.build.ui.api;

    requires consulo.local.history.api;

    requires consulo.application.impl;
    requires consulo.compiler.artifact.impl;
    requires consulo.build.ui.impl;

    exports consulo.compiler.impl.internal.artifact to consulo.ide.impl;
    exports consulo.compiler.impl.internal.action to consulo.ide.impl;
    exports consulo.compiler.impl.internal to consulo.ide.impl;

    opens consulo.compiler.impl.internal.action to consulo.component.impl;

    opens consulo.compiler.impl.internal to
        consulo.component.impl,
        consulo.util.xml.serializer;

    opens consulo.compiler.impl.internal.state to consulo.component.impl;
    opens consulo.compiler.impl.internal.exection to consulo.util.xml.serializer;
    opens consulo.compiler.impl.internal.lsp to com.google.gson;
}