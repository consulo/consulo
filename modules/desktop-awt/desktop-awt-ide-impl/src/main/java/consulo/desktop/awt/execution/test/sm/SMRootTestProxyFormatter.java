package consulo.desktop.awt.execution.test.sm;

import consulo.execution.test.sm.runner.SMTestProxy;

public interface SMRootTestProxyFormatter {
    void format(SMTestProxy.SMRootTestProxy testProxy, TestTreeRenderer renderer);
}
