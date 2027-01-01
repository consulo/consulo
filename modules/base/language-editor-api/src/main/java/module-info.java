/**
 * @author VISTALL
 * @since 2022-02-13
 */
@SuppressWarnings("module")
module consulo.language.editor.api {
    // TODO obsolete dep
    requires java.desktop;

    requires transitive consulo.code.editor.api;
    requires transitive consulo.file.editor.api;
    requires transitive consulo.language.api;
    requires transitive consulo.language.code.style.api;
    requires transitive consulo.undo.redo.api;
    requires transitive consulo.virtual.file.status.api;
    requires static consulo.virtual.file.system.http.api;

    requires static it.unimi.dsi.fastutil;

    requires static consulo.http.api;
    requires consulo.external.service.api;
    requires consulo.util.jdom;

    exports consulo.language.editor;
    exports consulo.language.editor.action;
    exports consulo.language.editor.action.list;
    exports consulo.language.editor.annotation;
    exports consulo.language.editor.bidi;
    exports consulo.language.editor.codeStyle;
    exports consulo.language.editor.colorScheme.setting;
    exports consulo.language.editor.completion;
    exports consulo.language.editor.completion.lookup;
    exports consulo.language.editor.completion.lookup.event;
    exports consulo.language.editor.codeFragment;
    exports consulo.language.editor.documentation;
    exports consulo.language.editor.generation;
    exports consulo.language.editor.gutter;
    exports consulo.language.editor.folding;
    exports consulo.language.editor.floatingToolbar;
    exports consulo.language.editor.hierarchy;
    exports consulo.language.editor.codeBlock;
    exports consulo.language.editor.highlight;
    exports consulo.language.editor.hint;
    exports consulo.language.editor.highlight.usage;
    exports consulo.language.editor.inject;
    exports consulo.language.editor.indentation;
    exports consulo.language.editor.codeVision;
    exports consulo.language.editor.inlay;
    exports consulo.language.editor.inlay.setting;
    exports consulo.language.editor.inlay.chain;
    exports consulo.language.editor.inspection;
    exports consulo.language.editor.inspection.localize;
    exports consulo.language.editor.inspection.reference;
    exports consulo.language.editor.inspection.scheme;
    exports consulo.language.editor.inspection.scheme.event;
    exports consulo.language.editor.intention;
    exports consulo.language.editor.intention.preview;
    exports consulo.language.editor.localize;
    exports consulo.language.editor.moveUpDown;
    exports consulo.language.editor.moveLeftRight;
    exports consulo.language.editor.navigation;
    exports consulo.language.editor.packageDependency;
    exports consulo.language.editor.parameterInfo;
    exports consulo.language.editor.postfixTemplate;
    exports consulo.language.editor.rawHighlight;
    exports consulo.language.editor.readerMode;
    exports consulo.language.editor.scope;
    exports consulo.language.editor.scope.dialog;
    exports consulo.language.editor.scope.localize;
    exports consulo.language.editor.scratch;
    exports consulo.language.editor.structureView;
    exports consulo.language.editor.surroundWith;
    exports consulo.language.editor.todo;
    exports consulo.language.editor.template;
    exports consulo.language.editor.template.macro;
    exports consulo.language.editor.template.context;
    exports consulo.language.editor.template.event;
    exports consulo.language.editor.testIntegration;
    exports consulo.language.editor.util;
    exports consulo.language.editor.wolfAnalyzer;

    exports consulo.language.editor.internal to
        consulo.build.ui.api,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.endpoint.api,
        consulo.endpoint.impl,
        consulo.execution.debug.impl,
        consulo.file.editor.impl,
        consulo.ide.api,
        consulo.ide.impl,
        consulo.headless.ide.impl,
        consulo.it,
        consulo.language.editor.impl,
        consulo.language.editor.ui.api,
        consulo.language.index.impl,
        consulo.version.control.system.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.server.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.language.editor.internal.parameterInfo to
        consulo.desktop.awt.ide.impl,
        consulo.ide.impl,
        consulo.language.editor.impl,
        consulo.lsp.ide.impl,
        consulo.test.impl;

    exports consulo.language.editor.internal.action to
        consulo.desktop.awt.ide.impl,
        consulo.ide.impl,
        consulo.language.editor.impl,
        consulo.language.editor.refactoring.impl;

    exports consulo.language.editor.internal.hierarchy to
        consulo.desktop.awt.ide.impl,
        consulo.desktop.qt.ide.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.test.impl,
        consulo.language.editor.impl,
        consulo.lsp.ide.impl,
        consulo.usage.impl,
        consulo.web.ide;

    exports consulo.language.editor.internal.inlay to
        consulo.ide.impl,
        consulo.language.editor.impl;

    exports consulo.language.editor.internal.inspection to
        consulo.ide.impl,
        consulo.language.editor.impl;

    exports consulo.language.editor.internal.intention to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.execution.impl,
        consulo.ide.impl,
        consulo.language.editor.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl,
        consulo.headless.ide.impl,
        consulo.it;
    
    exports consulo.language.editor.internal.postfixTemplate to
        consulo.ide.impl,
        consulo.language.editor.impl;

    opens consulo.language.editor to consulo.util.xml.serializer;
    opens consulo.language.editor.inspection.scheme to consulo.util.xml.serializer;
}