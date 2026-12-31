// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui;

import consulo.application.Application;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Length;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.LabeledBuilder;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * A question for the name of a list, and whether it is the default one.
 */
public abstract class GroupInputDialog {
    private static final int MIN_WIDTH = 24;

    protected final Project myProject;
    private final @Nullable Component myParent;

    protected GroupInputDialog(Project project, @Nullable Component parent) {
        myProject = project;
        myParent = parent;
    }

    @RequiredUIAccess
    protected abstract TextBox createComponent();

    protected CompletableFuture<BookmarkGroup> showAndGetGroup(
        LocalizeValue title,
        LocalizeValue okText,
        GroupInputValidator validator,
        boolean isDefault,
        @RequiredUIAccess Task task
    ) {
        Descriptor descriptor = new Descriptor(title, okText, validator, isDefault);
        DialogService service = Application.get().getInstance(DialogService.class);
        return (myParent == null ? service.build(myProject, descriptor) : service.build(myParent, descriptor))
            .showAsync()
            .thenCompose(value -> {
                BookmarkGroup group = task.run(descriptor.getName(), descriptor.isDefault());
                return group == null ? CompletableFuture.failedFuture(new CancellationException()) : CompletableFuture.completedFuture(group);
            });
    }

    protected interface Task {
        @Nullable BookmarkGroup run(String name, boolean isDefault);
    }

    private class Descriptor extends DialogDescriptor {
        private final LocalizeValue myOkText;
        private final GroupInputValidator myValidator;
        private final boolean myInitialDefault;

        private @Nullable TextBox myNameBox;
        private @Nullable CheckBox myDefaultBox;

        private Descriptor(LocalizeValue title, LocalizeValue okText, GroupInputValidator validator, boolean isDefault) {
            super(title);
            myOkText = okText;
            myValidator = validator;
            myInitialDefault = isDefault;
        }

        private String getName() {
            String name = myNameBox == null ? null : myNameBox.getValue();
            return name == null ? "" : name.trim();
        }

        private boolean isDefault() {
            return myDefaultBox != null && Boolean.TRUE.equals(myDefaultBox.getValue());
        }

        @Override
        @RequiredUIAccess
        public Component createCenterComponent(Disposable uiDisposable) {
            TextBox nameBox = createComponent();
            nameBox.addValidator(name -> {
                LocalizeValue error = myValidator.getErrorText(name);
                return error == null || error.isEmpty() ? null : new TextBox.ValidationInfo(error.get());
            });
            nameBox.addValueListener(event -> {
                nameBox.validate();
                updateOkButtonState();
            });
            myNameBox = nameBox;

            CheckBox defaultBox = CheckBox.create(BookmarkLocalize.dialogGroupCheckboxLabel(), myInitialDefault);
            defaultBox.setToolTipText(BookmarkLocalize.dialogGroupHelpTooltip());
            myDefaultBox = defaultBox;

            VerticalLayout layout = VerticalLayout.create(Space.MEDIUM);
            layout.add(LabeledBuilder.filled(BookmarkLocalize.dialogGroupMessageLabel(), nameBox));
            layout.add(defaultBox);
            layout.setMinWidth(Length.ofFont(MIN_WIDTH));
            return layout;
        }

        @Override
        @RequiredUIAccess
        public @Nullable Component getPreferredFocusedComponent() {
            return myNameBox;
        }

        @Override
        public boolean doUpdateOkButtonState() {
            return myValidator.getErrorText(getName()) == null;
        }

        @Override
        protected DialogOkAction createOkAction() {
            return new DialogOkAction(myOkText);
        }
    }
}
