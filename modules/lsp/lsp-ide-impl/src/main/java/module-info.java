import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
@NullMarked
module consulo.lsp.ide.impl {
    requires consulo.lsp.ui.impl;
    requires consulo.headless.ide.impl;
    requires consulo.lsp.server.impl;
    requires com.google.gson;
    requires consulo.annotation;
    requires jakarta.inject;
    requires consulo.container.api;
    requires consulo.application.api;
    requires consulo.application.impl;
    requires consulo.application.ui.api;
    requires consulo.component.api;
    requires consulo.logging.api;
    requires consulo.platform.api;
    requires consulo.platform.impl;
    requires consulo.ui.api;
    requires consulo.util.concurrent;
    requires consulo.util.lang;
    requires consulo.project.api;
    requires consulo.project.ui.api;
    requires consulo.ui.ex.api;
    requires consulo.datacontext.api;
    requires consulo.code.editor.api;
    requires consulo.document.api;
    requires consulo.language.api;
    requires consulo.language.editor.api;
    requires consulo.language.editor.impl;
    requires consulo.find.api;
    requires consulo.localize.api;
    requires consulo.util.dataholder;
    requires consulo.lsp.server.api;
    requires consulo.configurable.api;
    requires consulo.file.chooser.api;
    requires consulo.disposer.api;
    requires consulo.file.editor.api;
    requires consulo.file.editor.impl;
    requires consulo.build.ui.api;
    requires consulo.execution.api;
    requires consulo.execution.test.api;
    requires consulo.execution.test.sm.api;
    requires consulo.virtual.file.system.api;
    requires consulo.mcp.server.impl;
    requires args4j;

    opens consulo.lsp.ide.impl.internal.startup to args4j;
    opens consulo.lsp.ide.impl.internal.settings to com.google.gson;
    opens consulo.lsp.ide.impl.internal.banner to com.google.gson;

    provides consulo.container.boot.ContainerStartup with consulo.lsp.ide.impl.internal.startup.LspContainerStartup;
    provides consulo.platform.internal.PlatformInternal with consulo.lsp.ide.impl.internal.platform.LspPlatformInternalImpl;
}
