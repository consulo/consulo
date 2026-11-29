import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2020-10-24
 */
@NullMarked
@SuppressWarnings("module")
module consulo.ui.api {
    requires consulo.util.lang;
    requires consulo.util.collection;
    requires consulo.util.concurrent;
    requires consulo.util.concurrent.coroutine;
    requires consulo.util.dataholder;
    requires consulo.localize.api;
    requires consulo.disposer.api;

    requires consulo.container.api;

    exports consulo.ui;
    exports consulo.ui.annotation;
    exports consulo.ui.clipboard;
    exports consulo.ui.color;
    exports consulo.ui.cursor;
    exports consulo.ui.event;
    exports consulo.ui.event.details;
    exports consulo.ui.font;
    exports consulo.ui.chart;
    exports consulo.ui.graph;
    exports consulo.ui.grid;
    exports consulo.ui.grid.color;
    exports consulo.ui.grid.editor;
    exports consulo.ui.image;
    exports consulo.ui.image.canvas;
    exports consulo.ui.image.viewer;
    exports consulo.ui.layout;
    exports consulo.ui.layout.event;
    exports consulo.ui.messageList;
    exports consulo.ui.model;
    exports consulo.ui.style;
    exports consulo.ui.util;

    exports consulo.ui.image.internal;

    exports consulo.ui.internal to
        consulo.application.impl,
        consulo.color.scheme.ui.api,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.diff.impl,
        consulo.external.service.impl,
        consulo.ide.impl,
        consulo.headless.ui.impl,
        consulo.it,
        consulo.language.editor.impl,
        consulo.test.impl,
        consulo.ui.ex.api,
        consulo.ui.ex.awt.api,
        consulo.ui.ex.impl,
        consulo.ui.impl,
        consulo.web.editor.impl,
        consulo.project.api,
        consulo.project.ui.api,
        consulo.project.ui.impl,
        consulo.review.impl,
        consulo.lsp.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl,
        consulo.welcome.screen.impl;

    uses consulo.ui.image.IconLibraryDescriptor;
    uses consulo.ui.internal.UIInternal;
}