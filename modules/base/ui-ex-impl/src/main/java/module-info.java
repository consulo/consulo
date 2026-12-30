/**
 * @author VISTALL
 * @since 2026-07-27
 */
@SuppressWarnings("module")
module consulo.ui.ex.impl {
    requires transitive consulo.ui.ex.api;
    requires transitive consulo.ui.ex.awt.api;
    requires transitive consulo.application.impl;
    requires transitive consulo.project.ui.api;
    requires transitive consulo.language.api;
    requires transitive consulo.code.editor.api;
    requires consulo.configurable.api;
    requires consulo.process.api;
    requires consulo.ui.impl;
    requires consulo.util.nodep;
    requires gnu.trove;
    requires com.sun.jna;

    exports consulo.ui.ex.impl.internal to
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
        consulo.web.ui.impl;

    exports consulo.ui.ex.impl.internal.clipboard to
        consulo.desktop.ide.impl,
        consulo.headless.ide.impl,
        consulo.it,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;
    exports consulo.ui.ex.impl.internal.util to consulo.ide.impl;

    exports consulo.ui.ex.impl.internal.action to
        consulo.language.editor.impl,
        consulo.it,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.awt.os.mac,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl,
        consulo.project.ui.impl,
        consulo.version.control.system.impl,
        consulo.welcome.screen.impl;

    exports consulo.ui.ex.impl.internal.popup to
        consulo.version.control.system.distributed.impl;

    exports consulo.ui.ex.impl.internal.popup.action to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl;

    exports consulo.ui.ex.impl.internal.keymap to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.ide.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.it,
        consulo.web.ui.impl;

    exports consulo.ui.ex.impl.internal.keymap.setting to consulo.ide.impl;
    exports consulo.ui.ex.impl.internal.scheme to
        consulo.file.template.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.language.editor.impl;

    exports consulo.ui.ex.impl.internal.customization to
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.os.mac,
        consulo.ide.impl;

    exports consulo.ui.ex.impl.internal.animation to
        consulo.code.editor.impl,
        consulo.desktop.awt.ui.impl;

    opens consulo.ui.ex.impl.internal.keymap to consulo.util.xml.serializer;
    opens consulo.ui.ex.impl.internal.customization to consulo.util.xml.serializer;
    opens consulo.ui.ex.impl.internal.hint to consulo.util.xml.serializer;
    opens consulo.ui.ex.impl.internal.animation to com.sun.jna;
}
