/**
 * @author VISTALL
 * @since 2022-01-13
 */
@SuppressWarnings("module")
module consulo.ui.impl {
    requires consulo.annotation;
    requires consulo.proxy;
    requires consulo.disposer.api;
    requires consulo.logging.api;
    requires consulo.container.api;
    requires consulo.ui.api;
    requires consulo.localize.api;
    requires com.google.protobuf;
    requires tools.jackson.core;
    requires com.dslplatform.json;
    requires consulo.component.api;
    requires consulo.application.api;

    requires consulo.base.localize.library;
    requires consulo.base.icon.library;

    requires consulo.util.collection;
    requires consulo.util.dataholder;
    requires consulo.util.lang;
    requires consulo.util.io;
    requires consulo.util.xml.serializer;

    requires it.unimi.dsi.fastutil;

    opens consulo.ui.impl.style to consulo.util.xml.serializer;

    exports consulo.ui.impl to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.ide.impl,
        consulo.test.impl,
        consulo.ui.ex.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.ui.impl.clipboard to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.ui.impl.font to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.ide.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.language.editor.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.ui.impl.font.file to
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.image to
        consulo.application.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.ui.impl.model to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.ide.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.ui.impl.chart to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.chart.model to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.chart.model.axis to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.chart.model.formatter to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.chart.model.legend to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.chart.model.updater to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.messageList to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.avatar to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.graph to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.image.viewer to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.tree to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.table to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.lsp.ui.impl,
        consulo.web.ui.impl;

    exports consulo.ui.impl.style to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.project.ui.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl,
        consulo.welcome.screen.impl;
}