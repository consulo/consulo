/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.ide.impl.idea.usages.impl;

import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.impl.internal.IdeaModalityState;
import consulo.application.impl.internal.performance.PerformanceWatcher;
import consulo.application.internal.ProgressWrapper;
import consulo.application.internal.TooManyUsagesStatus;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.function.Processors;
import consulo.codeEditor.CodeInsightColors;
import consulo.codeEditor.util.RangeBlinker;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.TextAttributes;
import consulo.content.scope.SearchScope;
import consulo.disposer.Disposer;
import consulo.document.util.Segment;
import consulo.find.FindManager;
import consulo.ide.impl.idea.usages.UsageLimitUtil;
import consulo.ide.impl.idea.util.containers.ContainerUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationType;
import consulo.project.ui.wm.ToolWindowId;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.event.HyperlinkEvent;
import consulo.ui.ex.action.KeyboardShortcut;
import consulo.ui.ex.awt.Messages;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awt.util.Alarm;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.usage.*;
import consulo.usage.localize.UsageLocalize;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.event.ActionEvent;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

class SearchForUsagesRunnable implements Runnable {
    private static final String FIND_OPTIONS_HREF_TARGET = "FindOptions";
    private static final String SEARCH_IN_PROJECT_HREF_TARGET = "SearchInProject";
    private static final String LARGE_FILES_HREF_TARGET = "LargeFiles";
    private static final String SHOW_PROJECT_FILE_OCCURRENCES_HREF_TARGET = "SHOW_PROJECT_FILE_OCCURRENCES";

    private final AtomicInteger myUsageCountWithoutDefinition = new AtomicInteger(0);
    private final AtomicReference<Usage> myFirstUsage = new AtomicReference<>();
   
    private final Project myProject;
    private final AtomicReference<UsageViewInternal> myUsageViewRef;
    private final UsageViewPresentation myPresentation;
    private final UsageTarget[] mySearchFor;
    private final Supplier<UsageSearcher> mySearcherFactory;
    private final FindUsagesProcessPresentation myProcessPresentation;
   
    private final SearchScope mySearchScopeToWarnOfFallingOutOf;
    private final UsageViewManager.UsageViewStateListener myListener;
    private final UsageViewManagerImpl myUsageViewManager;
    private final AtomicInteger myOutOfScopeUsages = new AtomicInteger();

    SearchForUsagesRunnable(
        UsageViewManagerImpl usageViewManager,
        Project project,
        AtomicReference<UsageViewInternal> usageViewRef,
        UsageViewPresentation presentation,
        UsageTarget[] searchFor,
        Supplier<UsageSearcher> searcherFactory,
        FindUsagesProcessPresentation processPresentation,
        SearchScope searchScopeToWarnOfFallingOutOf,
        UsageViewManager.@Nullable UsageViewStateListener listener
    ) {
        myProject = project;
        myUsageViewRef = usageViewRef;
        myPresentation = presentation;
        mySearchFor = searchFor;
        mySearcherFactory = searcherFactory;
        myProcessPresentation = processPresentation;
        mySearchScopeToWarnOfFallingOutOf = searchScopeToWarnOfFallingOutOf;
        myListener = listener;
        myUsageViewManager = usageViewManager;
    }

    private static String createOptionsHtml(UsageTarget[] searchFor) {
        KeyboardShortcut shortcut = UsageViewUtil.getShowUsagesWithSettingsShortcut(searchFor);
        String shortcutText = "";
        if (shortcut != null) {
            shortcutText = "&nbsp;(" + KeymapUtil.getShortcutText(shortcut) + ")";
        }
        return "<a href='" + FIND_OPTIONS_HREF_TARGET + "'>" + UsageLocalize.linkDisplayNameFindOptions() + "</a>" + shortcutText;
    }

    private static String createSearchInProjectHtml() {
        return "<a href='" + SEARCH_IN_PROJECT_HREF_TARGET + "'>" + UsageLocalize.linkDisplayNameSearchInProject() + "</a>";
    }

    private static void notifyByFindBalloon(
        @Nullable ComponentEventListener<Component, HyperlinkEvent> listener,
        NotificationType info,
        FindUsagesProcessPresentation processPresentation,
        Project project,
        List<String> lines
    ) {
        UsageViewContentManager.getInstance(project); // in case tool window not registered

        Collection<VirtualFile> largeFiles = processPresentation.getLargeFiles();
        List<String> resultLines = new ArrayList<>(lines);
        ComponentEventListener<Component, HyperlinkEvent> resultListener = listener;
        if (!largeFiles.isEmpty()) {
            String shortMessage = "(<a href='" + LARGE_FILES_HREF_TARGET + "'>" +
                UsageLocalize.largeFilesWereIgnored(largeFiles.size())
                + "</a>)";

            resultLines.add(shortMessage);
            resultListener = addHrefHandling(resultListener, LARGE_FILES_HREF_TARGET, () -> {
                LocalizeValue detailedMessage = detailedLargeFilesMessage(largeFiles);
                List<String> strings = new ArrayList<>(lines);
                strings.add(detailedMessage.get());
                //noinspection SSBasedInspection
                ToolWindowManager.getInstance(project)
                    .notifyByBalloon(ToolWindowId.FIND, info, wrapInHtml(strings), PlatformIconGroup.actionsFind(), listener);
            });
        }

        Runnable searchIncludingProjectFileUsages = processPresentation.searchIncludingProjectFileUsages();
        if (searchIncludingProjectFileUsages != null) {
            resultLines.add(
                UsageLocalize.messageOccurrencesInProjectConfigurationFilesAreSkipped() + " " +
                "<a href='" + SHOW_PROJECT_FILE_OCCURRENCES_HREF_TARGET + "'>" + UsageLocalize.messageIncludeThem() + "</a>"
            );
            resultListener = addHrefHandling(resultListener, SHOW_PROJECT_FILE_OCCURRENCES_HREF_TARGET, searchIncludingProjectFileUsages);
        }

        //noinspection SSBasedInspection
        ToolWindowManager.getInstance(project)
            .notifyByBalloon(ToolWindowId.FIND, info, wrapInHtml(resultLines), PlatformIconGroup.actionsFind(), resultListener);
    }

    private static ComponentEventListener<Component, HyperlinkEvent> addHrefHandling(
        @Nullable ComponentEventListener<Component, HyperlinkEvent> listener,
        String hrefTarget,
        Runnable handler
    ) {
        return event -> {
            if (event.getDescription().equals(hrefTarget)) {
                handler.run();
            }
            else if (listener != null) {
                listener.onEvent(event);
            }
        };
    }

    private static String wrapInHtml(List<String> strings) {
        return XmlStringUtil.wrapInHtml(StringUtil.join(strings, "<br>"));
    }

    private static LocalizeValue detailedLargeFilesMessage(Collection<VirtualFile> largeFiles) {
        return UsageLocalize.filesAreTooLargeLargeAndCannotBeScanned(
            largeFiles.size(),
            "<br> " + StringUtil.join(
                ContainerUtil.getFirstItems(new ArrayList<>(largeFiles), 10),
                SearchForUsagesRunnable::presentableFileInfo,
                "<br> "
            ) + "<br> "
        );
    }

    private static String presentableFileInfo(VirtualFile vFile) {
        return getPresentablePath(vFile) + "&nbsp;(" + UsageViewManagerImpl.presentableSize(UsageViewManagerImpl.getFileLength(vFile)) + ")";
    }

    private static String getPresentablePath(VirtualFile virtualFile) {
        return "'" + ReadAction.compute(virtualFile::getPresentableUrl) + "'";
    }

    private ComponentEventListener<Component, HyperlinkEvent> createGotToOptionsListener(UsageTarget[] targets) {
        return event -> {
            if (event.getDescription().equals(FIND_OPTIONS_HREF_TARGET)) {
                FindManager.getInstance(myProject).showSettingsAndFindUsages(targets);
            }
        };
    }

    private ComponentEventListener<Component, HyperlinkEvent> createSearchInProjectListener() {
        return event -> {
            if (event.getDescription().equals(SEARCH_IN_PROJECT_HREF_TARGET)) {
                PsiElement psiElement = getPsiElement(mySearchFor);
                if (psiElement != null) {
                    FindManager.getInstance(myProject).findUsagesInScope(psiElement, GlobalSearchScope.projectScope(myProject));
                }
            }
        };
    }

    private static PsiElement getPsiElement(UsageTarget[] searchFor) {
        return searchFor[0] instanceof PsiElementUsageTarget elementUsageTarget
            ? ReadAction.compute(elementUsageTarget::getElement) : null;
    }

    @RequiredReadAction
    private static void flashUsageScriptaculously(Usage usage) {
        if (!(usage instanceof UsageInfo2UsageAdapter usageInfo)) {
            return;
        }
        UIAccess uiAccess = UIAccess.current();
        usageInfo.openTextEditorAsync(true).whenCompleteAsync((editor, error) -> {
            if (error != null || editor == null || editor.isDisposed()) {
                return;
            }
            TextAttributes attributes =
                EditorColorsManager.getInstance().getGlobalScheme().getAttributes(CodeInsightColors.BLINKING_HIGHLIGHTS_ATTRIBUTES);

            RangeBlinker rangeBlinker = new RangeBlinker(editor, attributes, 6);
            List<Segment> segments = new ArrayList<>();
            Predicate<Segment> processor = Processors.cancelableCollectProcessor(segments);
            ReadAction.run(() -> {
                if (usageInfo.isValid()) {
                    usageInfo.processRangeMarkers(processor);
                }
            });
            rangeBlinker.resetMarkers(segments);
            rangeBlinker.startBlinking();
        }, uiAccess);
    }

    private UsageViewInternal getUsageView(ProgressIndicator indicator) {
        UsageViewInternal usageView = myUsageViewRef.get();
        if (usageView != null) {
            return usageView;
        }
        int usageCount = myUsageCountWithoutDefinition.get();
        if (usageCount >= 2 || usageCount == 1 && myProcessPresentation.isShowPanelIfOnlyOneUsage()) {
            usageView = myUsageViewManager.newUsageView(myPresentation, mySearchFor, mySearcherFactory);
            if (myUsageViewRef.compareAndSet(null, usageView)) {
                // associate progress only if created successfully, otherwise Dispose will cancel the actual progress, see IDEA-195542
                usageView.associateProgress(indicator);
                openView(usageView);
                Usage firstUsage = myFirstUsage.get();
                if (firstUsage != null) {
                    UsageViewInternal finalUsageView = usageView;
                    myProject.getApplication().runReadAction(() -> finalUsageView.appendUsage(firstUsage));
                }
            }
            else {
                UsageViewInternal finalUsageView = usageView;
                // later because dispose does some sort of swing magic e.g. AnAction.unregisterCustomShortcutSet()
                myProject.getUIAccess().give(() -> Disposer.dispose(finalUsageView));
            }
            return myUsageViewRef.get();
        }
        return null;
    }

    private void openView(UsageViewInternal usageView) {
        myProject.getUIAccess().give(() -> {
            if (myProject.isDisposed()) {
                return;
            }
            myUsageViewManager.addContent(usageView, myPresentation);
            if (myListener != null) {
                myListener.usageViewCreated(usageView);
            }
            myUsageViewManager.showToolWindow(false);
        });
    }

    @Override
    public void run() {
        PerformanceWatcher.Snapshot snapshot = PerformanceWatcher.takeSnapshot();

        AtomicBoolean findUsagesStartedShown = new AtomicBoolean();
        searchUsages(findUsagesStartedShown);
        endSearchForUsages(findUsagesStartedShown);

        snapshot.logResponsivenessSinceCreation("Find Usages");
    }

    private void searchUsages(AtomicBoolean findStartedBalloonShown) {
        ProgressIndicator current = ProgressManager.getInstance().getProgressIndicator();
        if (current == null) {
            throw new IllegalStateException("must run find usages under progress");
        }
        ProgressIndicator indicator = ProgressWrapper.unwrapAll(current);
        TooManyUsagesStatus.createFor(indicator);
        Alarm findUsagesStartedBalloon = new Alarm();
        findUsagesStartedBalloon.addRequest(
            () -> {
                notifyByFindBalloon(null, NotificationType.WARNING, myProcessPresentation, myProject,
                    Collections.singletonList(XmlStringUtil.escapeText(UsageViewManagerImpl.getProgressTitle(myPresentation)))
                );
                findStartedBalloonShown.set(true);
            },
            300,
            IdeaModalityState.nonModal()
        );
        UsageSearcher usageSearcher = mySearcherFactory.get();

        Application application = myProject.getApplication();
        usageSearcher.generate(usage -> {
            ProgressIndicator currentIndicator = ProgressManager.getInstance().getProgressIndicator();
            if (currentIndicator == null) {
                throw new IllegalStateException("must run find usages under progress");
            }
            ProgressIndicator originalIndicator = ProgressWrapper.unwrapAll(current);
            ProgressManager.checkCanceled();

            if (!UsageViewManagerImpl.isInScope(usage, mySearchScopeToWarnOfFallingOutOf)) {
                myOutOfScopeUsages.incrementAndGet();
                return true;
            }

            boolean incrementCounter = !UsageViewManager.isSelfUsage(usage, mySearchFor);

            if (incrementCounter) {
                int usageCount = myUsageCountWithoutDefinition.incrementAndGet();
                if (usageCount == 1 && !myProcessPresentation.isShowPanelIfOnlyOneUsage()) {
                    myFirstUsage.compareAndSet(null, usage);
                }

                UsageViewInternal usageView = getUsageView(originalIndicator);

                TooManyUsagesStatus tooManyUsagesStatus = TooManyUsagesStatus.getFrom(originalIndicator);
                if (usageCount > UsageLimitUtil.USAGES_LIMIT && tooManyUsagesStatus.switchTooManyUsagesStatus()) {
                    UsageViewManagerImpl.showTooManyUsagesWarningLater(
                        myProject,
                        tooManyUsagesStatus,
                        originalIndicator,
                        myPresentation,
                        usageCount,
                        usageView
                    );
                }
                tooManyUsagesStatus.pauseProcessingIfTooManyUsages();
                if (usageView != null) {
                    application.runReadAction(() -> usageView.appendUsage(usage));
                }
            }
            return true;
        });
        if (getUsageView(indicator) != null) {
            application.invokeLater(() -> myUsageViewManager.showToolWindow(true), myProject.getDisposed());
        }
        Disposer.dispose(findUsagesStartedBalloon);
        application.invokeLater(
            () -> {
                if (findStartedBalloonShown.get()) {
                    myProject.getInstance(ToolWindowManager.class).hideToolWindowBalloon(ToolWindowId.FIND);
                }
            },
            myProject.getDisposed()
        );
    }

    private void endSearchForUsages(final AtomicBoolean findStartedBalloonShown) {
        Application application = myProject.getApplication();
        assert !application.isDispatchThread() : Thread.currentThread();
        int usageCount = myUsageCountWithoutDefinition.get();
        if (usageCount == 0 && myProcessPresentation.isShowNotFoundMessage()) {
            application.invokeLater(
                new Runnable() {
                    @Override
                    public void run() {
                        if (myProcessPresentation.isCanceled()) {
                            notifyByFindBalloon(
                                null,
                                NotificationType.WARNING,
                                myProcessPresentation,
                                myProject,
                                Collections.singletonList(UsageLocalize.messageUsageSearchWasCanceled().get())
                            );
                            findStartedBalloonShown.set(false);
                            return;
                        }

                        List<Action> notFoundActions = myProcessPresentation.getNotFoundActions();
                        LocalizeValue message = UsageLocalize.dialogNoUsagesFoundIn(
                            StringUtil.decapitalize(myPresentation.getUsagesString()),
                            myPresentation.getScopeText()
                        );

                        if (notFoundActions.isEmpty()) {
                            List<String> lines = new ArrayList<>();
                            lines.add(message.map((Function<String, String>) XmlStringUtil::escapeText).get());
                            if (myOutOfScopeUsages.get() != 0) {
                                lines.add(UsageViewManagerImpl.outOfScopeMessage(
                                    myOutOfScopeUsages.get(),
                                    mySearchScopeToWarnOfFallingOutOf
                                ));
                            }
                            if (myProcessPresentation.isShowFindOptionsPrompt()) {
                                lines.add(createOptionsHtml(mySearchFor));
                            }
                            NotificationType type = myOutOfScopeUsages.get() == 0 ? NotificationType.INFORMATION : NotificationType.WARNING;
                            notifyByFindBalloon(createGotToOptionsListener(mySearchFor), type, myProcessPresentation, myProject, lines);
                            findStartedBalloonShown.set(false);
                        }
                        else {
                            List<String> titles = new ArrayList<>(notFoundActions.size() + 1);
                            titles.add(UsageLocalize.dialogButtonOk().get());
                            for (Action action : notFoundActions) {
                                Object value = action.getValue(FindUsagesProcessPresentation.NAME_WITH_MNEMONIC_KEY);
                                if (value == null) {
                                    value = action.getValue(Action.NAME);
                                }

                                titles.add((String) value);
                            }

                            int option = Messages.showDialog(
                                myProject,
                                message.get(),
                                UsageLocalize.dialogTitleInformation().get(),
                                ArrayUtil.toStringArray(titles),
                                0,
                                UIUtil.getInformationIcon()
                            );

                            if (option > 0) {
                                notFoundActions.get(option - 1).actionPerformed(new ActionEvent(this, 0, titles.get(option)));
                            }
                        }
                    }
                },
                application.getNoneModalityState(),
                myProject.getDisposed()
            );
        }
        else if (usageCount == 1 && !myProcessPresentation.isShowPanelIfOnlyOneUsage()) {
            application.invokeLater(
                () -> {
                    Usage usage = myFirstUsage.get();
                    if (usage.calcNavigateOptions().canNavigate()) {
                        NavigationRunner.navigate(myProject, usage, true);
                        flashUsageScriptaculously(usage);
                    }
                    List<String> lines = new ArrayList<>();

                    lines.add(UsageLocalize.messageOnlyOneUsageFound().get());
                    if (myOutOfScopeUsages.get() != 0) {
                        lines.add(UsageViewManagerImpl.outOfScopeMessage(myOutOfScopeUsages.get(), mySearchScopeToWarnOfFallingOutOf));
                    }
                    lines.add(createOptionsHtml(mySearchFor));
                    NotificationType type = myOutOfScopeUsages.get() == 0 ? NotificationType.INFORMATION : NotificationType.WARNING;
                    notifyByFindBalloon(createGotToOptionsListener(mySearchFor), type, myProcessPresentation, myProject, lines);
                },
                application.getNoneModalityState(),
                myProject.getDisposed()
            );
        }
        else {
            UsageViewInternal usageView = myUsageViewRef.get();
            if (usageView != null) {
                usageView.drainQueuedUsageNodes();
                usageView.setSearchInProgress(false);
            }

            List<String> lines;
            ComponentEventListener<Component, HyperlinkEvent> hyperlinkListener;
            if (myOutOfScopeUsages.get() == 0 || getPsiElement(mySearchFor) == null) {
                lines = Collections.emptyList();
                hyperlinkListener = null;
            }
            else {
                lines = Arrays.asList(
                    UsageViewManagerImpl.outOfScopeMessage(myOutOfScopeUsages.get(), mySearchScopeToWarnOfFallingOutOf),
                    createSearchInProjectHtml()
                );
                hyperlinkListener = createSearchInProjectListener();
            }

            if (!myProcessPresentation.getLargeFiles().isEmpty()
                || myOutOfScopeUsages.get() != 0
                || myProcessPresentation.searchIncludingProjectFileUsages() != null) {
                application.invokeLater(
                    () -> {
                        NotificationType type = myOutOfScopeUsages.get() == 0 ? NotificationType.INFORMATION : NotificationType.WARNING;
                        notifyByFindBalloon(hyperlinkListener, type, myProcessPresentation, myProject, lines);
                    },
                    application.getNoneModalityState(),
                    myProject.getDisposed()
                );
            }
        }

        if (myListener != null) {
            application.invokeLater(
                () -> myListener.findingUsagesFinished(myUsageViewRef.get()),
                application.getNoneModalityState(),
                myProject.getDisposed()
            );
        }
    }
}
