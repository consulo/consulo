// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.language.editor.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.PossiblyDumbAware;
import consulo.codeEditor.Editor;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ex.action.ShortcutProvider;
import consulo.ui.ex.action.ShortcutSet;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public class IntentionActionWithTextCaching implements Comparable<IntentionActionWithTextCaching>, PossiblyDumbAware, ShortcutProvider {
    private final List<LocalQuickFix> myOptionIntentions = new ArrayList<>();
    private final List<LocalQuickFix> myOptionErrorFixes = new ArrayList<>();
    private final List<LocalQuickFix> myOptionInspectionFixes = new ArrayList<>();
    private final LocalizeValue myText;
    private final IntentionItem myItem;
    private final LocalizeValue myDisplayName;
    private final @Nullable Image myIcon;

    IntentionActionWithTextCaching(IntentionItem item) {
        this(item, item.getText(), null, (__1, __2) -> {
        });
    }

    IntentionActionWithTextCaching(
        IntentionActionDescriptor descriptor,
        BiConsumer<? super IntentionActionWithTextCaching, ? super IntentionItem> markInvoked
    ) {
        this(descriptor.getItem(), descriptor.getDisplayName(), descriptor.getIcon(), markInvoked);
    }

    private IntentionActionWithTextCaching(
        IntentionItem item,
        LocalizeValue displayName,
        @Nullable Image icon,
        BiConsumer<? super IntentionActionWithTextCaching, ? super IntentionItem> markInvoked
    ) {
        myIcon = icon;
        myText = item.getText();
        myItem = new MyItem(item, markInvoked);
        myDisplayName = displayName;
    }

    public LocalizeValue getText() {
        return myText;
    }

    void addIntention(LocalQuickFix fix) {
        myOptionIntentions.add(fix);
    }

    void addErrorFix(LocalQuickFix fix) {
        myOptionErrorFixes.add(fix);
    }

    void addInspectionFix(LocalQuickFix fix) {
        myOptionInspectionFixes.add(fix);
    }

    public IntentionItem getItem() {
        return myItem;
    }

    public List<LocalQuickFix> getOptionIntentions() {
        return myOptionIntentions;
    }

    public List<LocalQuickFix> getOptionErrorFixes() {
        return myOptionErrorFixes;
    }

    public List<LocalQuickFix> getOptionInspectionFixes() {
        return myOptionInspectionFixes;
    }

    public List<LocalQuickFix> getOptionActions() {
        return ContainerUtil.concat(myOptionIntentions, myOptionErrorFixes, myOptionInspectionFixes);
    }

    public LocalizeValue getToolName() {
        return myDisplayName;
    }

    @Override
    public String toString() {
        return getText().get();
    }

    @Override
    @SuppressWarnings("unchecked")
    public int compareTo(IntentionActionWithTextCaching other) {
        QuickFix<?> fix = myItem.getFix();
        QuickFix<?> otherFix = other.myItem.getFix();
        if (fix instanceof Comparable comparable) {
            return comparable.compareTo(otherFix);
        }
        if (otherFix instanceof Comparable comparable) {
            return -comparable.compareTo(fix);
        }
        return getText().compareTo(other.getText());
    }

    @Nullable Image getIcon() {
        return myIcon;
    }

    @Override
    public boolean isDumbAware() {
        return myItem.isDumbAware();
    }

    @Override
    public @Nullable ShortcutSet getShortcut() {
        return myItem.getFix() instanceof ShortcutProvider shortcutProvider ? shortcutProvider.getShortcut() : null;
    }

    /**
     * Marks the item as executed to hide it from the popup to avoid invoking it twice accidentally
     */
    private class MyItem implements IntentionItem {
        private final IntentionItem myDelegate;
        private final BiConsumer<? super IntentionActionWithTextCaching, ? super IntentionItem> myMarkInvoked;

        MyItem(IntentionItem delegate, BiConsumer<? super IntentionActionWithTextCaching, ? super IntentionItem> markInvoked) {
            myDelegate = delegate;
            myMarkInvoked = markInvoked;
        }

        @Override
        public IntentionItem getOriginal() {
            return myDelegate;
        }

        @Override
        public QuickFix<? super ProblemDescriptor> getFix() {
            return myDelegate.getFix();
        }

        @Override
        public LocalizeValue getText() {
            return myText;
        }

        @Override
        @RequiredReadAction
        public boolean isAvailable(Project project, @Nullable Editor editor, PsiFile file) {
            return myDelegate.isAvailable(project, editor, file);
        }

        @Override
        public void invoke(Project project, @Nullable Editor editor, PsiFile file) {
            myDelegate.invoke(project, editor, file);
            myMarkInvoked.accept(IntentionActionWithTextCaching.this, myDelegate);
        }

        @Override
        @RequiredReadAction
        public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile file) {
            return myDelegate.generatePreview(project, editor, file);
        }

        @Override
        public boolean startInWriteAction() {
            return myDelegate.startInWriteAction();
        }

        @Override
        public @Nullable PsiElement getElementToMakeWritable(PsiFile currentFile) {
            return myDelegate.getElementToMakeWritable(currentFile);
        }

        @Override
        public boolean isDumbAware() {
            return myDelegate.isDumbAware();
        }

        @Override
        public String toString() {
            return myDelegate.toString();
        }
    }
}
