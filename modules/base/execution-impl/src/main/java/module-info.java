/**
 * @author VISTALL
 * @since 2022-08-08
 */
@SuppressWarnings("module")
module consulo.execution.impl {
    requires consulo.mcp.server.api;
    requires consulo.lsp.server.api;
    requires com.google.gson;
    requires consulo.execution.api;
    requires consulo.configuration.editor.api;
    requires static consulo.task.api;

    requires com.google.common;
    requires jediterm.core;

    // TODO remove in future
    requires consulo.ui.ex.awt.api;
    requires java.desktop;
    requires forms.rt;

    exports consulo.execution.impl.internal to consulo.ide.impl;
    exports consulo.execution.impl.internal.action to
        consulo.ide.impl,
        consulo.execution.debug.impl;

    exports consulo.execution.impl.internal.configuration to
        consulo.ide.impl;

    opens consulo.execution.impl.internal.configuration to
        consulo.component.impl;

    exports consulo.execution.impl.internal.dashboard to consulo.ide.impl;
    exports consulo.execution.impl.internal.dashboard.tree to consulo.ide.impl;
    exports consulo.execution.impl.internal.service to consulo.ide.impl;
    exports consulo.execution.impl.internal.ui to consulo.ide.impl;

    exports consulo.execution.impl.internal.ui.layout to
        consulo.ide.impl,
        consulo.execution.debug.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl;

    exports consulo.execution.impl.internal.ui.layout.action to
        consulo.ide.impl,
        consulo.execution.debug.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl;

    exports consulo.execution.impl.internal.dashboard.action to consulo.execution.debug.impl;

    opens consulo.execution.impl.internal.ui.layout.action to consulo.component.impl;

    opens consulo.execution.impl.internal.action to consulo.component.impl;

    opens consulo.execution.impl.internal.service to consulo.component.impl, consulo.util.xml.serializer;

    opens consulo.execution.impl.internal.dashboard to consulo.util.xml.serializer;

    opens consulo.execution.impl.internal.ui.layout to consulo.util.xml.serializer;

    exports consulo.execution.impl.internal.console to consulo.ide.impl;

    opens consulo.execution.impl.internal.console to consulo.util.xml.serializer, consulo.component.impl;

    opens consulo.execution.impl.internal to consulo.util.xml.serializer;
    opens consulo.execution.impl.internal.compound to consulo.util.xml.serializer, consulo.execution.api;
    exports consulo.execution.impl.internal.lsp to consulo.execution.debug.impl;
    opens consulo.execution.impl.internal.lsp to com.google.gson;
}