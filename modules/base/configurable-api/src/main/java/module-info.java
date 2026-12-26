import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2022-01-20
 */
@NullMarked
@SuppressWarnings("module")
module consulo.configurable.api {
    // TODO [VISTALL] obsolete dep
    requires java.desktop;

    requires transitive consulo.annotation;
    requires transitive consulo.project.api;
    requires transitive consulo.ui.api;
    requires transitive consulo.base.localize.library;

    requires static consulo.ui.ex.api;

    exports consulo.configurable;
    exports consulo.configurable.localize;
    exports consulo.configurable.search;

    exports consulo.configurable.internal to
        consulo.ai.impl,
        consulo.code.editor.impl,
        consulo.ide.impl,
        consulo.language.editor.api,
        consulo.language.code.style.ui.api,
        consulo.ide.api,
        consulo.task.impl,
        consulo.continuous.integration.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ui.ex.awt.api,
        consulo.ui.ex.impl,
        consulo.execution.debug.impl,
        consulo.remote.server.impl,
        consulo.execution.impl,
        consulo.web.browser.impl,
        consulo.configuration.editor.api,
        consulo.language.inject.advanced.impl,
        consulo.external.service.impl,
        consulo.credential.storage.impl,
        consulo.language.copyright.impl,
        consulo.version.control.system.api,
        consulo.version.control.system.distributed.api,
        consulo.language.editor.todo.impl,
        consulo.http.impl,
        consulo.version.control.system.impl,
        consulo.test.impl,
        consulo.project.ui.impl,
        consulo.configurable.impl;
}