/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInsight.intention.impl.config;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.ide.impl.idea.codeInsight.daemon.impl.CleanupOnScopeIntention;
import consulo.ide.impl.idea.codeInsight.daemon.impl.EditCleanupProfileIntentionAction;
import consulo.ide.impl.idea.codeInspection.actions.CleanupAllIntention;
import consulo.ide.impl.idea.codeInspection.actions.CleanupInspectionIntention;
import consulo.ide.impl.idea.codeInspection.actions.RunInspectionIntention;
import consulo.ide.impl.idea.codeInspection.ex.DisableInspectionToolAction;
import consulo.ide.impl.idea.codeInspection.ex.EditInspectionToolsSettingsAction;
import consulo.ide.impl.idea.codeInspection.ex.EditInspectionToolsSettingsInSuppressedPlaceIntention;
import consulo.language.editor.inspection.GlobalInspectionTool;
import consulo.language.editor.inspection.GlobalSimpleInspectionTool;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.scheme.GlobalInspectionToolWrapper;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.inspection.scheme.LocalInspectionToolWrapper;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.IntentionManager;
import consulo.language.editor.intention.QuickFixWrapper;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.internal.intention.IntentionManagerSettings;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.Lists;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * @author dsl
 */
@Singleton
@ServiceImpl
public class IntentionManagerImpl extends IntentionManager implements Disposable {
    private static final Logger LOG = Logger.getInstance(IntentionManagerImpl.class);

    private final List<IntentionAction> myActions = Lists.newLockFreeCopyOnWriteList();

    private final Provider<IntentionManagerSettings> mySettingsProvider;

    @Inject
    public IntentionManagerImpl(Application application, Provider<IntentionManagerSettings> settingsProvider) {
        mySettingsProvider = settingsProvider;

        addAction(new EditInspectionToolsSettingsInSuppressedPlaceIntention());

        application.getExtensionPoint(IntentionAction.class).forEachExtensionSafe(this::addAction);
    }

    @Override
    
    public List<IntentionAction> getStandardIntentionOptions(HighlightDisplayKey displayKey, PsiElement context) {
        List<IntentionAction> options = new ArrayList<>();
        options.add(new EditInspectionToolsSettingsAction(displayKey));
        options.add(new RunInspectionIntention(displayKey));
        options.add(new DisableInspectionToolAction(displayKey));
        return options;
    }

    @Override
    public @Nullable IntentionAction createFixAllIntention(InspectionToolWrapper toolWrapper, IntentionAction action) {
        if (toolWrapper instanceof LocalInspectionToolWrapper) {
            Class aClass = action.getClass();
            if (action instanceof QuickFixWrapper) {
                aClass = ((QuickFixWrapper) action).getFix().getClass();
            }
            return new CleanupInspectionIntention(toolWrapper, aClass, action.getText());
        }
        else if (toolWrapper instanceof GlobalInspectionToolWrapper) {
            GlobalInspectionTool wrappedTool = ((GlobalInspectionToolWrapper) toolWrapper).getTool();
            if (wrappedTool instanceof GlobalSimpleInspectionTool && (action instanceof LocalQuickFix || action instanceof QuickFixWrapper)) {
                Class aClass = action.getClass();
                if (action instanceof QuickFixWrapper) {
                    aClass = ((QuickFixWrapper) action).getFix().getClass();
                }
                return new CleanupInspectionIntention(toolWrapper, aClass, action.getText());
            }
        }
        else {
            throw new AssertionError("unknown tool: " + toolWrapper);
        }
        return null;
    }

    @Override
    
    public LocalQuickFix convertToFix(final IntentionAction action) {
        if (action instanceof LocalQuickFix) {
            return (LocalQuickFix) action;
        }
        return new LocalQuickFix() {
            @Override
            
            public LocalizeValue getName() {
                return action.getText();
            }

            @Override
            public boolean startInWriteAction() {
                return action.startInWriteAction();
            }

            @Override
            public @Nullable PsiElement getElementToMakeWritable(PsiFile currentFile) {
                return action.getElementToMakeWritable(currentFile);
            }

            @Override
            @RequiredReadAction
            public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
                PsiElement element = previewDescriptor.getPsiElement();
                if (element == null || !IntentionPreviewUtils.isPreviewElement(element)) {
                    // the action must never be applied to the original file
                    return IntentionPreviewInfo.EMPTY;
                }
                return action.generatePreview(
                    project,
                    Objects.requireNonNull(IntentionPreviewUtils.getPreviewEditor()),
                    element.getContainingFile()
                );
            }

            @Override
            @RequiredReadAction
            public void applyFix(Project project, ProblemDescriptor descriptor) {
                PsiFile psiFile = descriptor.getPsiElement().getContainingFile();
                LazyEditor editor = new LazyEditor(psiFile);
                try {
                    action.invoke(project, editor, psiFile);
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
                finally {
                    editor.release();
                }
            }
        };
    }

    @Override
    public void addAction(IntentionAction action) {
        myActions.add(action);
    }

    @Override
    
    public IntentionAction[] getIntentionActions() {
        return ArrayUtil.stripTrailingNulls(myActions.toArray(new IntentionAction[myActions.size()]));
    }

    
    @Override
    public IntentionAction[] getAvailableIntentionActions() {
        IntentionManagerSettings settings = getSettings();

        List<IntentionAction> list = new ArrayList<>(myActions.size());
        for (IntentionAction action : myActions) {
            if (settings.isEnabled(action)) {
                list.add(action);
            }
        }
        return list.toArray(new IntentionAction[list.size()]);
    }

    
    @Override
    public IntentionAction createCleanupAllIntention() {
        return CleanupAllIntention.INSTANCE;
    }

    
    @Override
    public List<IntentionAction> getCleanupIntentionOptions() {
        ArrayList<IntentionAction> options = new ArrayList<>();
        options.add(EditCleanupProfileIntentionAction.INSTANCE);
        options.add(CleanupOnScopeIntention.INSTANCE);
        return options;
    }

    @Override
    public void dispose() {

    }

    
    private IntentionManagerSettings getSettings() {
        return mySettingsProvider.get();
    }
}
