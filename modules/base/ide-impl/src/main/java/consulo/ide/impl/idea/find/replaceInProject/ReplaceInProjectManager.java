// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.ide.impl.idea.find.replaceInProject;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.WriteAction;
import consulo.application.progress.ProgressBuilderFactory;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.document.Document;
import consulo.find.FindManager;
import consulo.find.FindModel;
import consulo.find.FindResult;
import consulo.find.FindSettings;
import consulo.find.localize.FindLocalize;
import consulo.ide.ServiceManager;
import consulo.ide.impl.idea.find.actions.FindInPathAction;
import consulo.ide.impl.idea.find.findInProject.FindInProjectManager;
import consulo.ide.impl.idea.find.impl.FindInProjectUtil;
import consulo.ide.impl.idea.find.impl.FindManagerImpl;
import consulo.ide.impl.idea.usages.impl.UsageViewImpl;
import consulo.ide.impl.idea.util.AdapterProcessor;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationGroup;
import consulo.project.ui.notification.NotificationService;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageBoxes;
import consulo.ui.MessageButtonRole;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.event.details.ModifiedInputDetails.Modifier;
import consulo.ui.ex.action.*;
import consulo.ui.ex.content.Content;
import consulo.undoRedo.CommandProcessor;
import consulo.usage.*;
import consulo.usage.rule.UsageInFile;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.Loop;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ref.SimpleReference;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.virtualFileSystem.ReadonlyStatusHandler;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class ReplaceInProjectManager {
    private static final NotificationGroup NOTIFICATION_GROUP = FindInPathAction.NOTIFICATION_GROUP;

    private final Project myProject;
    private final NotificationService myNotificationService;
    private boolean myIsFindInProgress;

    public static ReplaceInProjectManager getInstance(Project project) {
        return ServiceManager.getService(project, ReplaceInProjectManager.class);
    }

    @Inject
    public ReplaceInProjectManager(Project project, NotificationService notificationService) {
        myProject = project;
        myNotificationService = notificationService;
    }

    private static boolean hasReadOnlyUsages(Collection<? extends Usage> usages) {
        for (Usage usage : usages) {
            if (usage.isReadOnly()) {
                return true;
            }
        }

        return false;
    }

    static class ReplaceContext {
        private final UsageView usageView;
        private final FindModel findModel;
        private Set<Usage> excludedSet;

        ReplaceContext(UsageView usageView, FindModel findModel) {
            this.usageView = usageView;
            this.findModel = findModel;
        }

        
        public FindModel getFindModel() {
            return findModel;
        }

        
        public UsageView getUsageView() {
            return usageView;
        }

        
        Set<Usage> getExcludedSetCached() {
            if (excludedSet == null) {
                excludedSet = usageView.getExcludedUsages();
            }
            return excludedSet;
        }

        void invalidateExcludedSetCache() {
            excludedSet = null;
        }
    }

    /**
     * @param model would be used for replacing if not null, otherwise shared (project-level) model would be used
     */
    @RequiredUIAccess
    public void replaceInProject(DataContext dataContext, @Nullable FindModel model) {
        FindManager findManager = FindManager.getInstance(myProject);
        FindModel findModel;

        boolean isOpenInNewTabEnabled;
        boolean toOpenInNewTab;
        Content selectedContent = UsageViewContentManager.getInstance(myProject).getSelectedContent(true);
        if (selectedContent != null && selectedContent.isPinned()) {
            toOpenInNewTab = true;
            isOpenInNewTabEnabled = false;
        }
        else {
            toOpenInNewTab = FindSettings.getInstance().isShowResultsInSeparateView();
            isOpenInNewTabEnabled = UsageViewContentManager.getInstance(myProject).getReusableContentsCount() > 0;
        }
        if (model == null) {

            findModel = findManager.getFindInProjectModel().clone();
            findModel.setReplaceState(true);
            findModel.setOpenInNewTabEnabled(isOpenInNewTabEnabled);
            findModel.setOpenInNewTab(toOpenInNewTab);
            FindInProjectUtil.setDirectoryName(findModel, dataContext);
            FindInProjectUtil.initStringToFindFromDataContext(findModel, dataContext);
        }
        else {
            findModel = model;
            findModel.setOpenInNewTabEnabled(isOpenInNewTabEnabled);
        }

        findManager.showFindDialog(
            findModel,
            () -> {
                if (findModel.isReplaceState()) {
                    replaceInPath(findModel);
                }
                else {
                    FindInProjectManager.getInstance(myProject).findInPath(findModel);
                }
            }
        );
    }

    public void replaceInPath(FindModel findModel) {
        FindManager findManager = FindManager.getInstance(myProject);
        if (!findModel.isProjectScope() && FindInProjectUtil.getDirectory(findModel) == null && findModel.getModuleName() == null && findModel.getCustomScope() == null) {
            return;
        }

        UsageViewManager manager = UsageViewManager.getInstance(myProject);

        if (manager == null) {
            return;
        }
        findManager.getFindInProjectModel().copyFrom(findModel);
        FindModel findModelCopy = findModel.clone();

        UsageViewPresentation presentation = FindInProjectUtil.setupViewPresentation(findModelCopy);
        FindUsagesProcessPresentation processPresentation = FindInProjectUtil.setupProcessPresentation(myProject, true, presentation);
        processPresentation.setShowFindOptionsPrompt(findModel.isPromptOnReplace());

        UsageSearcherFactory factory = new UsageSearcherFactory(findModelCopy, processPresentation);
        searchAndShowUsages(manager, factory, findModelCopy, presentation, processPresentation);
    }

    private static class ReplaceInProjectTarget extends FindInProjectUtil.StringUsageTarget {
        ReplaceInProjectTarget(Project project, FindModel findModel) {
            super(project, findModel);
        }

        
        @Override
        public String getLongDescriptiveName() {
            UsageViewPresentation presentation = FindInProjectUtil.setupViewPresentation(myFindModel);
            return "Replace " + StringUtil.decapitalize(presentation.getToolwindowTitle()) + " with '" + myFindModel.getStringToReplace() + "'";
        }

        @Override
        public KeyboardShortcut getShortcut() {
            return ActionManager.getInstance().getKeyboardShortcut("ReplaceInPath");
        }

        @Override
        @RequiredUIAccess
        public void showSettings() {
            Content selectedContent = UsageViewContentManager.getInstance(myProject).getSelectedContent(true);
            Component component = selectedContent == null ? null : selectedContent.getUIComponent();
            ReplaceInProjectManager findInProjectManager = getInstance(myProject);
            findInProjectManager.replaceInProject(DataManager.getInstance().getDataContext(component), myFindModel);
        }
    }

    public void searchAndShowUsages(
        UsageViewManager manager,
        Supplier<UsageSearcher> usageSearcherFactory,
        final FindModel findModelCopy,
        UsageViewPresentation presentation,
        FindUsagesProcessPresentation processPresentation
    ) {
        presentation.setMergeDupLinesAvailable(false);
        ReplaceInProjectTarget target = new ReplaceInProjectTarget(myProject, findModelCopy);
        ((FindManagerImpl)FindManager.getInstance(myProject)).getFindUsagesManager().addToHistory(target);
        final ReplaceContext[] context = new ReplaceContext[1];
        manager.searchAndShowUsages(
            new UsageTarget[]{target},
            usageSearcherFactory,
            processPresentation,
            presentation,
            new UsageViewManager.UsageViewStateListener() {
                @Override
                public void usageViewCreated(UsageView usageView) {
                    context[0] = new ReplaceContext(usageView, findModelCopy);
                    addReplaceActions(context[0]);
                    usageView.setRerunAction(() -> {
                        UsageViewPresentation rerunPresentation = presentation.copy();
                        rerunPresentation.setOpenInNewTab(false);
                        searchAndShowUsages(manager, usageSearcherFactory, findModelCopy, rerunPresentation, processPresentation);
                    });
                }

                @Override
                @RequiredUIAccess
                public void findingUsagesFinished(UsageView usageView) {
                    if (context[0] != null && !processPresentation.isShowFindOptionsPrompt()) {
                        replaceUsagesUnderCommand(context[0], usageView.getUsages());
                        context[0].invalidateExcludedSetCache();
                    }
                }
            }
        );
    }

    /**
     * @param parent component which asks the question, its window stays below the message box
     * @return true if all occurrences have to be replaced
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> showReplaceAllConfirmDialog(
        Component parent,
        String usagesCount,
        String stringToFind,
        String filesCount,
        String stringToReplace
    ) {
        return MessageBoxBuilder.<Boolean>create()
            .asQuestion()
            .title(FindLocalize.findReplaceAllConfirmationTitle())
            .text(FindLocalize.findReplaceAllConfirmation(
                usagesCount,
                XmlStringUtil.escapeText(stringToFind),
                filesCount,
                XmlStringUtil.escapeText(stringToReplace)
            ))
            .richText()
            .button(MessageButtonRole.YES, FindLocalize.findReplaceCommand(), true)
            .asDefaultButton()
            .button(MessageButtonRole.CANCEL, false)
            .asExitButton()
            .showAsync(parent);
    }

    private static Set<VirtualFile> getFiles(ReplaceContext replaceContext, boolean selectedOnly) {
        Set<Usage> usages = selectedOnly ? replaceContext.getUsageView().getSelectedUsages() : replaceContext.getUsageView().getUsages();
        if (usages.isEmpty()) {
            return Collections.emptySet();
        }

        Set<VirtualFile> files = new HashSet<>();
        for (Usage usage : usages) {
            if (usage instanceof UsageInfo2UsageAdapter usageAdapter) {
                files.add(usageAdapter.getFile());
            }
        }
        return files;
    }

    private static Set<Usage> getAllUsagesForFile(ReplaceContext replaceContext, VirtualFile file) {
        Set<Usage> usages = replaceContext.getUsageView().getUsages();
        Set<Usage> result = new LinkedHashSet<>();
        for (Usage usage : usages) {
            if (usage instanceof UsageInfo2UsageAdapter usageAdapter && Objects.equals(usageAdapter.getFile(), file)) {
                result.add(usage);
            }
        }
        return result;
    }

    private void addReplaceActions(final ReplaceContext replaceContext) {
        replaceContext.getUsageView().addButtonToLowerPane(new LegacyDumbAwareAction(FindLocalize.findReplaceAllAction()) {
            {
                setShortcutSet(new CustomShortcutSet(KeyStroke.pressed(KeyCode.ENTER, Modifier.ALT, Modifier.SHIFT)));
            }

            @Override
            @RequiredUIAccess
            public void actionPerformed(AnActionEvent e) {
                Set<Usage> usages = replaceContext.getUsageView().getUsages();
                if (usages.isEmpty()) {
                    return;
                }
                Set<VirtualFile> files = getFiles(replaceContext, false);
                if (files.size() < 2) {
                    replaceUsagesUnderCommand(replaceContext, usages);
                    return;
                }
                showReplaceAllConfirmDialog(
                    replaceContext.getUsageView().getUIComponent(),
                    String.valueOf(usages.size()),
                    replaceContext.getFindModel().getStringToFind(),
                    String.valueOf(files.size()),
                    replaceContext.getFindModel().getStringToReplace()
                ).thenAcceptAsync(
                    confirmed -> {
                        if (Boolean.TRUE.equals(confirmed)) {
                            replaceUsagesUnderCommand(replaceContext, usages);
                        }
                    },
                    UIAccess.current()
                );
            }

            @Override
            public void update(AnActionEvent e) {
                e.getPresentation().setEnabled(!replaceContext.getUsageView().getUsages().isEmpty());
            }
        });

        replaceContext.getUsageView().addButtonToLowerPane(new LegacyAnAction() {
            {
                setShortcutSet(new CustomShortcutSet(KeyStroke.pressed(KeyCode.ENTER, Modifier.ALT)));
            }

            @Override
            @RequiredUIAccess
            public void actionPerformed(AnActionEvent e) {
                replaceUsagesUnderCommand(replaceContext, replaceContext.getUsageView().getSelectedUsages());
            }

            @Override
            public ActionUpdateThread getActionUpdateThread() {
                // the selection is read from the usage view tree, which is UI-only
                return ActionUpdateThread.EDT;
            }

            @Override
            public void update(AnActionEvent e) {
                Presentation presentation = e.getPresentation();
                presentation.setText(FindLocalize.findReplaceSelectedAction(replaceContext.getUsageView().getSelectedUsages().size()));
                presentation.setEnabled(!replaceContext.getUsageView().getSelectedUsages().isEmpty());
            }
        });
    }

    /**
     * Replaces the usages under a modal progress, a chunk of them in each write action on the UI thread - in between, the UI paints the
     * progress and handles Cancel. Each chunk is a command of its own; the commands share a group, so they undo as one.
     */
    private class ChunkedReplacement {
        private static final long CHUNK_NANOS = TimeUnit.MILLISECONDS.toNanos(50);

        private final ReplaceContext myReplaceContext;
        private final List<Usage> myUsages;
        private final Iterator<Usage> myIterator;
        private final Object myCommandGroup = new Object();
        private int myProcessed;
        private int myReplacedCount;
        private boolean myMalformed;
        private boolean myCancelled;
        private @Nullable VirtualFile myLastFile;

        ChunkedReplacement(ReplaceContext replaceContext, List<Usage> usages) {
            myReplaceContext = replaceContext;
            myUsages = usages;
            myIterator = usages.iterator();
        }

        @RequiredUIAccess
        CompletableFuture<?> start(UIAccess uiAccess) {
            return Application.get().getInstance(ProgressBuilderFactory.class)
                .newProgressBuilder(myProject, FindLocalize.findReplaceAllConfirmationTitle())
                .cancelable()
                .modal()
                .execute(uiAccess, () -> Coroutine.first(Loop.<Boolean>loopWhile(
                    more -> more == null || more,
                    UIAction.<Boolean, Boolean>apply((more, continuation) -> replaceChunkInCommand(ProgressIndicator.from(continuation)))
                )));
        }

        /**
         * @return true when the replaced usages were all well-formed and the replacement was not cancelled
         */
        boolean isSuccess() {
            return !myMalformed && !myCancelled;
        }

        List<Usage> getProcessedUsages() {
            return myUsages.subList(0, myProcessed);
        }

        @RequiredUIAccess
        private boolean replaceChunkInCommand(ProgressIndicator indicator) {
            boolean[] more = {false};
            CommandProcessor.getInstance().newCommand()
                .project(myProject)
                .name(FindLocalize.findReplaceCommand())
                .groupId(myCommandGroup)
                .inWriteAction()
                .run(() -> more[0] = replaceChunk(indicator));
            return more[0];
        }

        @RequiredUIAccess
        private boolean replaceChunk(ProgressIndicator indicator) {
            indicator.setIndeterminate(false);
            long deadline = System.nanoTime() + CHUNK_NANOS;
            while (myIterator.hasNext()) {
                if (indicator.isCanceled()) {
                    myCancelled = true;
                    return false;
                }

                Usage usage = myIterator.next();
                myProcessed++;
                indicator.setFraction((double) myProcessed / myUsages.size());

                if (usage instanceof UsageInFile usageInFile) {
                    VirtualFile virtualFile = usageInFile.getFile();
                    if (virtualFile != null && !virtualFile.equals(myLastFile)) {
                        indicator.setText2(LocalizeValue.of(virtualFile.getPresentableUrl()));
                        myLastFile = virtualFile;
                    }
                }

                ProgressManager.getInstance().executeNonCancelableSection(() -> {
                    try {
                        if (replaceUsage(usage, myReplaceContext.getFindModel(), myReplaceContext.getExcludedSetCached(), false)) {
                            myReplacedCount++;
                        }
                    }
                    catch (FindManager.MalformedReplacementStringException ex) {
                        markAsMalformedReplacement(myReplaceContext, usage);
                        myMalformed = true;
                    }
                });

                if (System.nanoTime() > deadline) {
                    break;
                }
            }
            return myIterator.hasNext();
        }
    }

    private static void markAsMalformedReplacement(ReplaceContext replaceContext, Usage usage) {
        replaceContext.getUsageView().excludeUsages(new Usage[]{usage});
    }

    @Deprecated
    public static void reportNumberReplacedOccurrences(Project project, int occurrences) {
    }

    public boolean replaceUsage(
        Usage usage,
        FindModel findModel,
        Set<Usage> excludedSet,
        boolean justCheck
    ) throws FindManager.MalformedReplacementStringException {
        SimpleReference<FindManager.MalformedReplacementStringException> exceptionResult = SimpleReference.create();
        boolean result = WriteAction.compute(() -> {
            if (excludedSet.contains(usage)) {
                return false;
            }

            Document document = ((UsageInfo2UsageAdapter)usage).getDocument();
            if (!document.isWritable()) {
                return false;
            }

            return ((UsageInfo2UsageAdapter)usage).processRangeMarkers(segment -> {
                int textOffset = segment.getStartOffset();
                int textEndOffset = segment.getEndOffset();
                SimpleReference<String> stringToReplace = SimpleReference.create();
                try {
                    if (!getStringToReplace(textOffset, textEndOffset, document, findModel, stringToReplace)) {
                        return true;
                    }
                    if (!stringToReplace.isNull() && !justCheck) {
                        document.replaceString(textOffset, textEndOffset, stringToReplace.get());
                    }
                }
                catch (FindManager.MalformedReplacementStringException e) {
                    exceptionResult.set(e);
                    return false;
                }
                return true;
            });
        });

        if (!exceptionResult.isNull()) {
            throw exceptionResult.get();
        }
        return result;
    }

    private boolean getStringToReplace(
        int textOffset,
        int textEndOffset,
        Document document,
        FindModel findModel,
        SimpleReference<? super String> stringToReplace
    ) throws FindManager.MalformedReplacementStringException {
        if (textOffset < 0 || textOffset >= document.getTextLength()) {
            return false;
        }
        if (textEndOffset < 0 || textEndOffset > document.getTextLength()) {
            return false;
        }
        FindManager findManager = FindManager.getInstance(myProject);
        CharSequence foundString = document.getCharsSequence().subSequence(textOffset, textEndOffset);
        PsiFile file = PsiDocumentManager.getInstance(myProject).getPsiFile(document);
        FindResult findResult =
            findManager.findString(document.getCharsSequence(), textOffset, findModel, file != null ? file.getVirtualFile() : null);
        if (!findResult.isStringFound() ||
            // find result should be in needed range
            !(findResult.getStartOffset() >= textOffset && findResult.getEndOffset() <= textEndOffset)) {
            return false;
        }

        stringToReplace.set(FindManager.getInstance(myProject)
            .getStringToReplace(foundString.toString(), findModel, textOffset, document.getText()));

        return true;
    }

    @RequiredUIAccess
    private void replaceUsagesUnderCommand(ReplaceContext replaceContext, Set<? extends Usage> usagesSet) {
        if (usagesSet.isEmpty()) {
            return;
        }

        List<Usage> usages = new ArrayList<>(usagesSet);
        Collections.sort(usages, UsageViewImpl.USAGE_COMPARATOR);

        UIAccess uiAccess = UIAccess.current();
        ensureUsagesWritable(replaceContext, usages).thenAcceptAsync(
            writable -> {
                if (Boolean.TRUE.equals(writable)) {
                    replaceUsages(replaceContext, usages, uiAccess);
                }
            },
            uiAccess
        );
    }

    @RequiredUIAccess
    private void replaceUsages(ReplaceContext replaceContext, List<Usage> usages, UIAccess uiAccess) {
        ChunkedReplacement replacement = new ChunkedReplacement(replaceContext, usages);
        replacement.start(uiAccess).whenComplete((result, error) -> uiAccess.give(() -> {
            UsageView usageView = replaceContext.getUsageView();
            // the usages left after a cancel stay in the view, to be replaced later
            usageView.removeUsagesBulk(replacement.getProcessedUsages());
            reportNumberReplacedOccurrences(myProject, replacement.myReplacedCount);
            replaceContext.invalidateExcludedSetCache();

            if (closeUsageViewIfEmpty(usageView, error == null && replacement.isSuccess())) {
                return;
            }
            if (usageView.getUIPreferredFocusableComponent() instanceof HasFocus component) {
                component.focus();
            }
        }));
    }

    @RequiredUIAccess
    private CompletableFuture<Boolean> ensureUsagesWritable(ReplaceContext replaceContext, Collection<? extends Usage> selectedUsages) {
        Set<VirtualFile> readOnlyFiles = null;
        for (Usage usage : selectedUsages) {
            VirtualFile file = ((UsageInFile)usage).getFile();

            if (file != null && !file.isWritable()) {
                if (readOnlyFiles == null) {
                    readOnlyFiles = new HashSet<>();
                }
                readOnlyFiles.add(file);
            }
        }

        if (readOnlyFiles != null) {
            ReadonlyStatusHandler.getInstance(myProject).ensureFilesWritable(readOnlyFiles);
        }

        if (hasReadOnlyUsages(selectedUsages)) {
            return MessageBoxes.okCancel()
                .asWarning()
                .title(FindLocalize.findReplaceOccurrencesInReadOnlyFilesTitle())
                .text(FindLocalize.findReplaceOccurrencesInReadOnlyFilesPrompt())
                .showAsync(replaceContext.getUsageView().getUIComponent());
        }
        return CompletableFuture.completedFuture(true);
    }

    private boolean closeUsageViewIfEmpty(UsageView usageView, boolean success) {
        if (usageView.getUsages().isEmpty()) {
            usageView.close();
            return true;
        }
        if (!success) {
            myNotificationService.newError(NOTIFICATION_GROUP)
                .content(LocalizeValue.localizeTODO("One or more malformed replacement strings"))
                .notify(myProject);
        }
        return false;
    }

    public boolean isWorkInProgress() {
        return myIsFindInProgress;
    }

    public boolean isEnabled() {
        return !myIsFindInProgress && !FindInProjectManager.getInstance(myProject).isWorkInProgress();
    }

    private class UsageSearcherFactory implements Supplier<UsageSearcher> {
        private final FindModel myFindModelCopy;
        private final FindUsagesProcessPresentation myProcessPresentation;

        private UsageSearcherFactory(FindModel findModelCopy, FindUsagesProcessPresentation processPresentation) {
            myFindModelCopy = findModelCopy;
            myProcessPresentation = processPresentation;
        }

        @Override
        public UsageSearcher get() {
            return processor -> {
                try {
                    myIsFindInProgress = true;

                    FindInProjectUtil.findUsages(
                        myFindModelCopy,
                        myProject,
                        new AdapterProcessor<>(processor, UsageInfo2UsageAdapter.CONVERTER),
                        myProcessPresentation
                    );
                }
                finally {
                    myIsFindInProgress = false;
                }
            };
        }
    }
}
