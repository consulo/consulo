/**
 * @author VISTALL
 * @since 2022-07-10
 */
@SuppressWarnings("module")
module consulo.version.control.system.impl {
    requires consulo.mcp.server.api;
    requires consulo.version.control.system.api;
    requires consulo.welcome.screen.api;
    requires consulo.ui.ex.api;
    requires consulo.code.editor.api;
    requires consulo.project.ui.view.api;
    requires consulo.project.ui.impl;
    requires consulo.external.service.api;
    requires consulo.find.api;
    requires consulo.diff.impl;

    requires consulo.execution.api;

    // TODO we need it?
    requires consulo.language.editor.api;
    requires consulo.language.editor.impl;
    requires consulo.language.impl;
    requires consulo.language.editor.ui.api;
    requires consulo.ui.ex.impl;

    exports consulo.versionControlSystem.impl.internal to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl,
        consulo.version.control.system.review.impl;
    exports consulo.versionControlSystem.impl.internal.action to consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.change to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.change.ui.awt to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl,
        consulo.local.history.impl;
    exports consulo.versionControlSystem.impl.internal.change.ui to
        consulo.ide.impl,
        consulo.local.history.impl;
    exports consulo.versionControlSystem.impl.internal.change.commited to consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.update to consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.commit to consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.change.action to consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.history to
        consulo.ide.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl;
    exports consulo.versionControlSystem.impl.internal.change.patch to
        consulo.ide.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.local.history.impl;
    exports consulo.versionControlSystem.impl.internal.change.shelf to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.patch to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl,
        consulo.version.control.system.review.impl;
    exports consulo.versionControlSystem.impl.internal.change.conflict to consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.checkin to consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.diff to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl,
        consulo.version.control.system.review.impl;
    exports consulo.versionControlSystem.impl.internal.util to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.annotate to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.contentAnnotation to consulo.ide.impl;
    exports consulo.versionControlSystem.impl.internal.patch.apply to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.version.control.system.review.impl;
    exports consulo.versionControlSystem.impl.internal.patch.tool to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.version.control.system.review.impl;

    opens consulo.versionControlSystem.impl.internal to consulo.util.xml.serializer;
    opens consulo.versionControlSystem.impl.internal.change.commited to consulo.util.xml.serializer;
    opens consulo.versionControlSystem.impl.internal.contentAnnotation to consulo.util.xml.serializer;
    opens consulo.versionControlSystem.impl.internal.change.conflict to
        consulo.util.xml.serializer,
        consulo.ui.ex.awt.api;
    opens consulo.versionControlSystem.impl.internal.change to consulo.util.xml.serializer;
    opens consulo.versionControlSystem.impl.internal.change.ignore to consulo.util.xml.serializer;
    opens consulo.versionControlSystem.impl.internal.change.ui to consulo.util.xml.serializer;
    opens consulo.versionControlSystem.impl.internal.change.shelf to consulo.util.xml.serializer;
    opens consulo.versionControlSystem.impl.internal.action to consulo.component.impl;
    opens consulo.versionControlSystem.impl.internal.checkout to consulo.component.impl;
    opens consulo.versionControlSystem.impl.internal.change.patch to consulo.component.impl;
    opens consulo.versionControlSystem.impl.internal.change.action to consulo.component.impl;
    opens consulo.versionControlSystem.impl.internal.change.ui.awt to consulo.proxy;
    opens consulo.versionControlSystem.impl.internal.commit to consulo.proxy;

    requires com.google.common;

    // TODO remove in future
    requires java.desktop;
    requires forms.rt;
    requires miglayout;
}
