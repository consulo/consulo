/**
 * @author VISTALL
 * @since 2026-12-05
 */
module consulo.execution.test.sm.impl {
    requires consulo.execution.test.sm.api;
    requires consulo.execution.test.impl;

    // TODO remove in future
    requires java.desktop;

    exports consulo.execution.test.sm.impl.internal.ui to consulo.desktop.awt.ide.impl;
}
