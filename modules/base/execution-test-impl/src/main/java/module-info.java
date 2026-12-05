/**
 * @author VISTALL
 * @since 08-Aug-22
 */
module consulo.execution.test.impl {
    requires consulo.execution.test.api;

    // TODO remove in future
    requires java.desktop;

    exports consulo.execution.test.impl.internal.ui to consulo.execution.test.sm.impl, consulo.desktop.awt.ide.impl;
}