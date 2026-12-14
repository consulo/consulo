/**
 * @author VISTALL
 * @since 2022-01-15
 */
@SuppressWarnings("module")
module consulo.sand.language.plugin {
    requires java.desktop;
    requires java.management;


    requires consulo.account.management.api;
    requires consulo.external.process.auth.helper;
    requires consulo.ai.api;
    requires consulo.builtin.web.server.api;
    requires consulo.color.scheme.api;
    requires consulo.compiler.api;
    requires consulo.compiler.artifact.api;
    requires consulo.execution.coverage.api;
    requires consulo.execution.debug.api;
    requires consulo.execution.profiler.api;
    requires consulo.execution.test.sm.api;
    requires consulo.external.system.api;
    requires consulo.file.template.api;
    requires consulo.grid.editor.api;
    requires consulo.http.api;
    requires consulo.ide.api;
    requires consulo.language.api;
    requires consulo.language.copyright.api;
    requires consulo.diagram.api;
    requires consulo.endpoint.api;
    requires consulo.language.editor.refactoring.api;
    requires consulo.language.spellchecker.editor.api;
    requires consulo.language.impl;
    requires consulo.language.editor.ui.api;
    requires consulo.module.creation.api;
    requires consulo.module.ui.api;
    requires consulo.remote.server.api;
    requires consulo.repository.ui.api;
    requires consulo.review.api;
    requires consulo.version.control.system.review.api;
    requires consulo.task.api;
    requires consulo.version.control.system.api;
    requires consulo.virtual.file.watcher.api;

    opens consulo.sandboxPlugin.colorScheme to consulo.ide.impl;
    opens consulo.sandboxPlugin.lang.spellchecker to consulo.util.xml.serializer;
    opens consulo.sandboxPlugin.ide.review to com.google.gson;
    opens consulo.sandboxPlugin.ide.coverage to consulo.util.xml.serializer, consulo.execution.api;
    opens consulo.sandboxPlugin.ide.profiler to consulo.util.xml.serializer;
    opens consulo.sandboxPlugin.ide.run to consulo.util.xml.serializer, consulo.execution.api;
    opens consulo.sandboxPlugin.lang.inspection to consulo.util.xml.serializer;
    opens consulo.sandboxPlugin.tasks to consulo.util.xml.serializer;
}
