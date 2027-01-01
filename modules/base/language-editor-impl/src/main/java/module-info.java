/**
 * @author VISTALL
 * @since 2022-03-23
 */
@SuppressWarnings("module")
module consulo.language.editor.impl {
    requires consulo.mcp.server.api;
    requires consulo.lsp.server.api;
    // TODO remove this dependency in future
    requires java.desktop;
    requires forms.rt;
    requires gnu.trove;
    requires it.unimi.dsi.fastutil;

    requires transitive consulo.language.editor.api;
    requires transitive consulo.file.template.api;

    requires consulo.external.service.api;
    requires consulo.undo.redo.api;
    requires consulo.application.impl;
    requires consulo.project.impl;
    requires consulo.language.editor.ui.api;
    requires consulo.color.scheme.ui.api;
    requires consulo.code.editor.impl;
    requires consulo.diff.api;
    requires consulo.ui.impl;

    requires consulo.language.impl;
    requires consulo.navigation.api;
    requires consulo.find.api;
    requires consulo.project.content.api;
    requires consulo.project.ui.api;
    requires consulo.version.control.system.api;
    requires consulo.web.browser.api;
    requires consulo.language.code.style.impl;
    requires consulo.language.editor.refactoring.api;
    requires consulo.project.ui.impl;
    requires consulo.project.ui.view.api;
    requires consulo.ui.ex.impl;

    exports consulo.language.editor.impl.action;
    exports consulo.language.editor.impl.codeVision;
    exports consulo.language.editor.impl.intention;
    exports consulo.language.editor.impl.highlight;
    exports consulo.language.editor.impl.inlay;
    exports consulo.language.editor.impl.inspection;
    exports consulo.language.editor.impl.inspection.reference;

    exports consulo.language.editor.impl.internal.action to consulo.ide.impl;
    exports consulo.language.editor.impl.internal to
        consulo.ide.impl,
        consulo.headless.ide.impl;
    exports consulo.language.editor.impl.internal.documentation to consulo.desktop.awt.ide.impl, consulo.ide.impl;
    exports consulo.language.editor.impl.internal.documentation.render to consulo.desktop.awt.editor.impl;
    exports consulo.language.editor.impl.internal.parameterInfo to consulo.desktop.awt.ide.impl, consulo.ide.impl, consulo.lsp.ide.impl;
    exports consulo.language.editor.impl.internal.folding to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.preview to consulo.it;
    exports consulo.language.editor.impl.internal.daemon to
        consulo.desktop.awt.ide.impl,
        consulo.ide.impl,
        consulo.it;
    exports consulo.language.editor.impl.internal.completion to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl;
    exports consulo.language.editor.impl.internal.completion.lookup to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl;
    exports consulo.language.editor.impl.internal.intention to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ide.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.web.editor.impl;
    exports consulo.language.editor.impl.internal.intention.preview to
        consulo.desktop.awt.ide.impl,
        consulo.desktop.qt.ide.impl,
        consulo.it,
        consulo.web.editor.impl;
    exports consulo.language.editor.impl.internal.parser to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.intention.setting to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.packageDependency to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.inspection.scheme to consulo.ide.impl, consulo.it;
    exports consulo.language.editor.impl.internal.inspection to
        consulo.ide.impl,
        consulo.it,
        consulo.headless.ide.impl;
    exports consulo.language.editor.impl.internal.inspection.setting to consulo.ide.impl, consulo.it;
    exports consulo.language.editor.impl.internal.psi to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.psi.path to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.template to
        consulo.ide.impl,
        consulo.it,
        consulo.lsp.ide.impl;
    exports consulo.language.editor.impl.internal.template.setting to
        consulo.it;
    exports consulo.language.editor.impl.internal.highlight to
        consulo.ide.impl,
        consulo.it,
        consulo.lsp.ide.impl,
        consulo.headless.ide.impl;
    exports consulo.language.editor.impl.internal.rawHighlight to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.richcopy to consulo.desktop.awt.ide.impl, consulo.ide.impl;
    exports consulo.language.editor.impl.internal.richcopy.model to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.richcopy.view to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.markup to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.version.control.system.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl,
        consulo.headless.ide.impl,
        consulo.it;
    exports consulo.language.editor.impl.internal.hint to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl;
    exports consulo.language.editor.impl.internal.hierarchy to
        consulo.desktop.awt.ide.impl,
        consulo.ide.impl;
    exports consulo.language.editor.impl.internal.hierarchy.scope to
        consulo.desktop.awt.ide.impl,
        consulo.ide.impl;

    exports consulo.language.editor.impl.internal.codeVision to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.codeVision.ui.model to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.codeVision.ui.renderers to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.codeVision.ui.renderers.painters to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.inlay to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.qt.editor.impl,
        consulo.ide.impl;
    exports consulo.language.editor.impl.internal.inlay.action to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.inlay.presentation to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.inlay.param to consulo.ide.impl;
    exports consulo.language.editor.impl.internal.inlay.setting to
        consulo.ide.impl,
        consulo.it;
    exports consulo.language.editor.impl.internal.find to
        consulo.ide.impl;
    exports consulo.language.editor.impl.internal.scope to
        consulo.ide.impl;

    opens consulo.language.editor.impl.internal.packageDependency to
        consulo.component.impl,
        consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.hierarchy to consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.inlay.setting to consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.readerMode to consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.structureView to consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.template to
        consulo.application.impl,
        consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.daemon to
        consulo.component.impl,
        consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.inspection to
        consulo.component.impl,
        consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.inspection.scheme to
        consulo.component.impl,
        consulo.util.xml.serializer;
    // listener calls via message-bus
    opens consulo.language.editor.impl.internal.rawHighlight to consulo.compiler.impl;
    opens consulo.language.editor.impl.internal.lsp to com.google.gson;
    opens consulo.language.editor.impl.internal.find to consulo.util.xml.serializer;
    opens consulo.language.editor.impl.internal.folding to consulo.util.xml.serializer;
}
