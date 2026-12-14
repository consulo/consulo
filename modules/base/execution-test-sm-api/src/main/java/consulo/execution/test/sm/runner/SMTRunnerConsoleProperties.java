/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.execution.test.sm.runner;

import consulo.navigation.NavigateOptions;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationPropertiesComponent;
import consulo.component.util.config.Storage;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.execution.action.Location;
import consulo.execution.configuration.RunConfiguration;
import consulo.execution.configuration.RunProfile;
import consulo.execution.executor.Executor;
import consulo.execution.test.TestConsoleProperties;
import consulo.execution.test.action.AbstractRerunFailedTestsAction;
import consulo.execution.test.sm.SMStacktraceParserEx;
import consulo.execution.test.sm.action.ImportTestsGroup;
import consulo.execution.ui.console.*;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiWhiteSpace;
import consulo.navigation.Navigatable;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;

import org.jspecify.annotations.Nullable;

/**
 * @author Roman Chernyatchik
 * Use {@link SMRunnerConsolePropertiesProvider} so importer
 * {@link AbstractImportTestsAction.ImportRunProfile#ImportRunProfile(VirtualFile, Project)}
 * would be able to create properties by read configuration and test navigation, rerun failed tests etc. would work on imported results
 */
public class SMTRunnerConsoleProperties extends TestConsoleProperties implements SMStacktraceParserEx {
    private final RunProfile myConfiguration;
    
    private final String myTestFrameworkName;
    private final CompositeFilter myCustomFilter;
    private boolean myIdBasedTestTree = false;
    private boolean myPrintTestingStartedTime = true;

    /**
     * @param config
     * @param testFrameworkName Prefix for storage which keeps runner settings. E.g. "RubyTestUnit"
     * @param executor
     */
    public SMTRunnerConsoleProperties(RunConfiguration config, String testFrameworkName, Executor executor) {
        this(config.getProject(), config, testFrameworkName, executor);
    }

    public SMTRunnerConsoleProperties(
        Project project,
        RunProfile config,
        String testFrameworkName,
        Executor executor
    ) {
        super(getStorage(testFrameworkName), project, executor);
        myConfiguration = config;
        myTestFrameworkName = testFrameworkName;
        myCustomFilter = new CompositeFilter(project);
    }

    
    private static Storage.PropertiesComponentStorage getStorage(String testFrameworkName) {
        return new Storage.PropertiesComponentStorage(testFrameworkName + "Support.", ApplicationPropertiesComponent.getInstance());
    }

    @Override
    public RunProfile getConfiguration() {
        return myConfiguration;
    }

    @Override
    public @Nullable AnAction createImportAction() {
        return new ImportTestsGroup(this);
    }

    public boolean isIdBasedTestTree() {
        return myIdBasedTestTree;
    }

    public void setIdBasedTestTree(boolean idBasedTestTree) {
        myIdBasedTestTree = idBasedTestTree;
    }

    public boolean isPrintTestingStartedTime() {
        return myPrintTestingStartedTime;
    }

    public void setPrintTestingStartedTime(boolean printTestingStartedTime) {
        myPrintTestingStartedTime = printTestingStartedTime;
    }

    @Override
    public @Nullable Navigatable getErrorNavigatable(Location<?> location, String stacktrace) {
        return getErrorNavigatable(location.getProject(), stacktrace);
    }

    @Override
    public @Nullable Navigatable getErrorNavigatable(final Project project, String stacktrace) {
        if (myCustomFilter.isEmpty()) {
            return null;
        }

        // iterate stacktrace lines find first navigatable line using
        // stacktrace filters
        int stacktraceLength = stacktrace.length();
        String[] lines = StringUtil.splitByLines(stacktrace);
        for (String line : lines) {
            Filter.Result result;
            try {
                result = myCustomFilter.applyFilter(line, stacktraceLength);
            }
            catch (Throwable t) {
                throw new RuntimeException("Error while applying " + myCustomFilter + " to '" + line + "'", t);
            }
            final HyperlinkInfo info = result != null ? result.getFirstHyperlinkInfo() : null;
            if (info != null) {

                // covers 99% use existing cases
                if (info instanceof FileHyperlinkInfo fileHyperlinkInfo) {
                    return fileHyperlinkInfo.getDescriptor();
                }

                // otherwise
                return new Navigatable() {
                    @Override
                    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
                        return Navigatable.uiNavigation(request -> {
                            info.navigate(project);
                        });
                    }

                    @Override
                    public NavigateOptions calcNavigateOptions() {
                        return NavigateOptions.SOURCE;
                    }

                };
            }
        }
        return null;
    }

    public void addStackTraceFilter(Filter filter) {
        myCustomFilter.addFilter(filter);
    }

    @Deprecated
    @RequiredReadAction
    protected @Nullable Navigatable findSuitableNavigatableForLine(Project project, VirtualFile file, int line) {
        // lets find first non-ws psi element
        Document doc = FileDocumentManager.getInstance().getDocument(file);
        PsiFile psi = doc == null ? null : PsiDocumentManager.getInstance(project).getPsiFile(doc);
        if (psi == null) {
            return null;
        }

        int offset = doc.getLineStartOffset(line);
        int endOffset = doc.getLineEndOffset(line);
        for (int i = offset + 1; i < endOffset; i++) {
            PsiElement el = psi.findElementAt(i);
            if (el != null && !(el instanceof PsiWhiteSpace)) {
                offset = el.getTextOffset();
                break;
            }
        }

        return OpenFileDescriptorFactory.getInstance(project).builder(file).offset(offset).build();
    }

    public boolean fixEmptySuite() {
        return false;
    }

    public @Nullable SMTestLocator getTestLocator() {
        return null;
    }

    public @Nullable TestProxyFilterProvider getFilterProvider() {
        return null;
    }

    public @Nullable AbstractRerunFailedTestsAction createRerunFailedTestsAction(ConsoleView consoleView) {
        return null;
    }

    
    public String getTestFrameworkName() {
        return myTestFrameworkName;
    }

    public boolean isUndefined() {
        return false;
    }
}
