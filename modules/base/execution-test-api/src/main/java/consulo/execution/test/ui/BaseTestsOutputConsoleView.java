/*
 * Copyright 2000-2012 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.execution.test.ui;

import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.test.*;
import consulo.execution.ui.console.Filter;
import consulo.execution.ui.console.*;
import consulo.process.ProcessHandler;
import consulo.process.event.ProcessEvent;
import consulo.ui.ex.HelpIdProvider;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.util.dataholder.Key;

import org.jspecify.annotations.Nullable;
import javax.swing.*;
import java.util.function.BiPredicate;

public abstract class BaseTestsOutputConsoleView implements ConsoleView, ObservableConsoleView, HelpIdProvider {
  private ConsoleView myConsole;
  private TestsOutputConsolePrinter myPrinter;
  protected TestConsoleProperties myProperties;
  protected TestResultsPanel myTestResultsPanel;

  public BaseTestsOutputConsoleView(TestConsoleProperties properties, AbstractTestProxy unboundOutputRoot) {
    myProperties = properties;

    TextConsoleBuilderFactory factory = TextConsoleBuilderFactory.getInstance();

    TextConsoleBuilder builder = factory.createBuilder(properties.getProject(), myProperties.getScope());
    builder.setViewer(!properties.isEditable());
    builder.setUsePredefinedMessageFilter(properties.isUsePredefinedMessageFilter());
    builder.setState(new TestConsoleState(!properties.isEditable()));

    myConsole = builder.getConsole();
    myPrinter = new TestsOutputConsolePrinter(this, properties, unboundOutputRoot);
    myProperties.setConsole(this);

    Disposer.register(this, myProperties);
    Disposer.register(this, myConsole);
  }

  public void initUI() {
    myTestResultsPanel = createTestResultsPanel();
    myTestResultsPanel.initUI();
    Disposer.register(this, myTestResultsPanel);
  }

  protected abstract TestResultsPanel createTestResultsPanel();

  @Override
  public void attachToProcess(ProcessHandler processHandler) {
    myConsole.attachToProcess(processHandler);
  }

  @Override
  public void print(String s, ConsoleViewContentType contentType) {
    printNew(printer -> printer.print(s, contentType));
  }

  @Override
  public void allowHeavyFilters() {
  }

  @Override
  public void setProcessTextFilter(@Nullable BiPredicate<ProcessEvent, Key> filter) {
    myConsole.setProcessTextFilter(filter);
  }

  @Override
  public @Nullable BiPredicate<ProcessEvent, Key> getProcessTextFilter() {
    return myConsole.getProcessTextFilter();
  }

  @Override
  public void clear() {
    myConsole.clear();
  }

  @Override
  public void scrollTo(int offset) {
    myConsole.scrollTo(offset);
  }

  @Override
  public void setOutputPaused(boolean value) {
    if (myPrinter != null) {
      myPrinter.pause(value);
    }
  }

  @Override
  public boolean isOutputPaused() {
    //noinspection SimplifiableConditionalExpression
    return myPrinter == null ? true : myPrinter.isPaused();
  }

  @Override
  public boolean hasDeferredOutput() {
    return myConsole.hasDeferredOutput();
  }

  @Override
  public void performWhenNoDeferredOutput(Runnable runnable) {
    myConsole.performWhenNoDeferredOutput(runnable);
  }

  @Override
  public void setHelpId(String helpId) {
    myConsole.setHelpId(helpId);
  }

  @Override
  public void addMessageFilter(Filter filter) {
    myConsole.addMessageFilter(filter);
  }

  @Override
  public void printHyperlink(String hyperlinkText, HyperlinkInfo info) {
    printNew(new HyperLink(hyperlinkText, info));
  }

  @Override
  public int getContentSize() {
    return myConsole.getContentSize();
  }

  @Override
  public boolean canPause() {
    return myPrinter != null && myPrinter.canPause() && myConsole.canPause();
  }

  @Override
  public consulo.ui.Component getUIComponent() {
    return myTestResultsPanel.getUIComponent();
  }

  @Override
  public consulo.ui.@Nullable Component getUIPreferredFocusableComponent() {
    return myTestResultsPanel.getPreferredFocusableComponent();
  }

  @Override
  public JComponent getComponent() {
    return (JComponent) TargetAWT.to(getUIComponent());
  }

  @Override
  public JComponent getPreferredFocusableComponent() {
    return myConsole.getPreferredFocusableComponent();
  }

  @Override
  public void dispose() {
    myPrinter = null;
    myProperties = null;
    myConsole = null;
  }

  @Override
  public void addChangeListener(ChangeListener listener, Disposable parent) {
    // a console which does not tell when its text changes - as for a plain run, the run is not brought to front on output
    if (myConsole instanceof ObservableConsoleView observableConsoleView) {
      observableConsoleView.addChangeListener(listener, parent);
    }
  }

  @Override
  
  public AnAction[] createConsoleActions() {
    return AnAction.EMPTY_ARRAY;
  }

  
  public ConsoleView getConsole() {
    return myConsole;
  }

  public TestsOutputConsolePrinter getPrinter() {
    return myPrinter;
  }

  private void printNew(Printable printable) {
    if (myPrinter != null) {
      myPrinter.onNewAvailable(printable);
    }
  }

  public TestConsoleProperties getProperties() {
    return myProperties;
  }

  @Override
  public @Nullable String getHelpId() {
    return "reference.runToolWindow.testResultsTab";
  }
}
