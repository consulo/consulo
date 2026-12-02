/**
 * @author VISTALL
 * @since 2022-02-21
 */
@SuppressWarnings("module")
module consulo.ui.ex.awt.api {
    requires java.desktop;

    requires transitive consulo.application.api;
    requires transitive consulo.application.ui.api;
    requires transitive consulo.application.content.api;
    requires transitive consulo.ui.ex.api;
    requires transitive consulo.color.scheme.api;
    requires transitive consulo.base.localize.library;
    requires transitive consulo.file.chooser.api;
    requires transitive consulo.project.ui.api;
    requires consulo.external.service.api;
    requires consulo.process.api;
    requires consulo.util.jna;

    requires static consulo.desktop.awt.eawt.wrapper;

    requires static consulo.desktop.awt.hacking;

    requires static imgscalr.lib;
    requires static com.sun.jna;
    requires static com.sun.jna.platform;

    exports consulo.ui.ex.awt;
    exports consulo.ui.ex.awt.action;
    exports consulo.ui.ex.awt.accessibility;
    exports consulo.ui.ex.awt.event;
    exports consulo.ui.ex.awt.hint;
    exports consulo.ui.ex.awt.html;
    exports consulo.ui.ex.awt.paint;
    exports consulo.ui.ex.awt.dualView;
    exports consulo.ui.ex.awt.dnd;
    exports consulo.ui.ex.awt.scroll;
    exports consulo.ui.ex.awt.table;
    exports consulo.ui.ex.awt.tree;
    exports consulo.ui.ex.awt.transferable;
    exports consulo.ui.ex.awt.tab;
    exports consulo.ui.ex.awt.tree.action;
    exports consulo.ui.ex.awt.tree.table;
    exports consulo.ui.ex.awt.update;
    exports consulo.ui.ex.awt.util;
    exports consulo.ui.ex.awt.speedSearch;
    exports consulo.ui.ex.awt.valueEditor;
    exports consulo.ui.ex.awt.popup;

    exports consulo.ui.ex.awt.internal to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.execution.debug.impl,
        consulo.external.system.api,
        consulo.ide.impl,
        consulo.language.editor.impl,
        consulo.language.editor.refactoring.api,
        consulo.language.editor.ui.api,
        consulo.ide.api,
        consulo.task.impl,
        consulo.project.ui.impl;

    exports consulo.ui.ex.awt.internal.laf;

    exports consulo.ui.ex.awt.internal.image to
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.ui.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.web.ui.impl;

    opens consulo.ui.ex.awt.tree to consulo.util.xml.serializer;
    opens consulo.ui.ex.awt.internal.laf to com.sun.jna;

    uses javax.imageio.spi.ImageReaderSpi;
}