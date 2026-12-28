import consulo.ui.ex.awtUnsafe.internal.TargetAWTFacade;

/**
 * @author VISTALL
 * @since 2022-01-29
 */
@SuppressWarnings("module")
module consulo.ui.ex.api {
    // todo obsolete dependency
    requires java.desktop;

    requires transitive consulo.application.api;
    requires transitive consulo.ui.api;
    requires transitive consulo.datacontext.api;
    requires transitive consulo.document.api;
    requires transitive consulo.navigation.api;
    requires transitive consulo.color.scheme.api;
    requires transitive consulo.base.localize.library;
    requires transitive kava.beans;

    requires static it.unimi.dsi.fastutil;

    exports consulo.ui.ex;
    exports consulo.ui.ex.popup;
    exports consulo.ui.ex.popup.event;
    exports consulo.ui.ex.action;
    exports consulo.ui.ex.action.coroutine;
    exports consulo.ui.ex.action.event;
    exports consulo.ui.ex.action.touchBar;
    exports consulo.ui.ex.action.util;
    exports consulo.ui.ex.toolbar;
    exports consulo.ui.ex.content;
    exports consulo.ui.ex.update;
    exports consulo.ui.ex.content.event;
    exports consulo.ui.ex.tree;

    opens consulo.ui.ex.tree to consulo.util.xml.serializer;
    exports consulo.ui.ex.util;
    exports consulo.ui.ex.event;
    exports consulo.ui.ex.font;
    exports consulo.ui.ex.awtUnsafe;
    exports consulo.ui.ex.keymap;
    exports consulo.ui.ex.keymap.localize;
    exports consulo.ui.ex.keymap.event;
    exports consulo.ui.ex.keymap.util;
    exports consulo.ui.ex.toolWindow;
    exports consulo.ui.ex.toolWindow.action;
    exports consulo.ui.ex.dialog;
    exports consulo.ui.ex.dialog.action;
    exports consulo.ui.ex.wizard;
    exports consulo.ui.ex.errorTreeView;
    exports consulo.ui.ex.grid;
    exports consulo.ui.ex.grid.action;
    exports consulo.ui.ex.grid.csv;
    exports consulo.ui.ex.grid.editor;

    opens consulo.ui.ex.grid.csv to consulo.util.xml.serializer;
    exports consulo.ui.ex.localize;
    exports consulo.ui.ex.tester;

    exports consulo.ui.ex.internal.actionholder;
    exports consulo.ui.ex.internal to
        consulo.ai.editor.impl,
        consulo.code.editor.api,
        consulo.code.editor.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.awt.os.mac,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.execution.api,
        consulo.execution.impl,
        consulo.file.template.impl,
        consulo.execution.debug.impl,
        consulo.execution.coverage.impl,
        consulo.external.service.impl,
        consulo.external.system.api,
        consulo.external.tool.impl,
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.headless.ui.impl,
        consulo.headless.ide.impl,
        consulo.it,
        consulo.language.editor.api,
        consulo.language.editor.impl,
        consulo.language.editor.refactoring.impl,
        consulo.language.inject.advanced.impl,
        consulo.module.content.api,
        consulo.project.ui.api,
        consulo.project.ui.impl,
        consulo.test.impl,
        consulo.ui.ex.awt.api,
        consulo.ui.ex.impl,
        consulo.version.control.system.distributed.impl,
        consulo.version.control.system.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.ui.ex.keymap.internal to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.ide.impl,
        consulo.ui.ex.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.ui.ex.awtUnsafe.internal to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.it,
        consulo.web.ui.impl;

    uses TargetAWTFacade;
}