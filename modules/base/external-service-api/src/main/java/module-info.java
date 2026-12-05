import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2022-07-21
 */
@NullMarked
@SuppressWarnings("module")
module consulo.external.service.api {
    requires transitive consulo.application.api;
    requires transitive consulo.project.api;
    requires consulo.configurable.api;
    requires consulo.ui.ex.api;

    exports consulo.externalService;
    exports consulo.externalService.update;
    exports consulo.externalService.statistic;
    exports consulo.externalService.localize;
    exports consulo.externalService.plugin;
    exports consulo.externalService.pluginAdvertiser;

    exports consulo.externalService.internal to
        consulo.desktop.ide.impl,
        consulo.external.service.impl,
        consulo.ide.impl,
        consulo.language.editor.impl;
    exports consulo.externalService.internal.startup to
        consulo.desktop.awt.ide.impl,
        consulo.desktop.qt.ide.impl,
        consulo.external.service.impl,
        consulo.ide.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide;
}