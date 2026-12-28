/*
 * Copyright 2013-2026 consulo.io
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
package consulo.ui.ex.impl.internal.scheme;

import consulo.dataContext.DataManager;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Button;
import consulo.ui.ButtonStyle;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.PseudoComponent;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ClickEvent;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The list of the schemes of a settings page, with a menu of what can be done with the selected one. The page keeps the schemes, and
 * calls {@link #update()} after any change of them.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public final class SchemeBar<T> implements PseudoComponent {
    /**
     * Only what was given is in the menu.
     */
    public static final class Builder<T> {
        private final Supplier<? extends List<? extends T>> mySchemes;
        private final Supplier<? extends @Nullable T> mySelected;
        private final Function<T, LocalizeValue> myName;
        private final Consumer<T> mySelect;

        private LocalizeValue myLabel = UILocalize.schemeBarLabel();
        private Predicate<T> myBuiltIn = scheme -> false;
        private Predicate<T> myProject = scheme -> false;
        private LocalizeValue myProjectNote = LocalizeValue.empty();
        private @Nullable Consumer<T> myReplaceInProject;
        private @Nullable BiConsumer<T, String> myCopyToProject;
        private @Nullable BiConsumer<T, String> myCopyToIde;
        private Predicate<T> myCanDuplicate = scheme -> true;
        private @Nullable BiConsumer<T, String> myDuplicate;
        private Predicate<T> myCanRename = scheme -> true;
        private @Nullable BiConsumer<T, String> myRename;
        private Predicate<T> myCanReset = scheme -> true;
        private Predicate<T> myChanged = scheme -> true;
        private @Nullable Consumer<T> myReset;
        private Predicate<T> myCanDelete = scheme -> true;
        private @Nullable Consumer<T> myDelete;
        private @Nullable Function<T, List<AnAction>> myOtherActions;

        private Builder(
            Supplier<? extends List<? extends T>> schemes,
            Supplier<? extends @Nullable T> selected,
            Function<T, LocalizeValue> name,
            Consumer<T> select
        ) {
            mySchemes = schemes;
            mySelected = selected;
            myName = name;
            mySelect = select;
        }

        public Builder<T> label(LocalizeValue label) {
            myLabel = label;
            return this;
        }

        /**
         * The schemes which are always there stand out in the list.
         */
        public Builder<T> builtIn(Predicate<T> builtIn) {
            myBuiltIn = builtIn;
            return this;
        }

        /**
         * @param note shown after the name of a scheme which is stored in the project
         */
        public Builder<T> project(Predicate<T> project, LocalizeValue note) {
            myProject = project;
            myProjectNote = note;
            return this;
        }

        /**
         * For a project with a single scheme, the user is asked before.
         */
        public Builder<T> replaceInProject(@RequiredUIAccess Consumer<T> replace) {
            myReplaceInProject = replace;
            return this;
        }

        /**
         * For a project with any number of schemes.
         *
         * @param copy called with the name of the new scheme
         */
        public Builder<T> copyToProject(@RequiredUIAccess BiConsumer<T, String> copy) {
            myCopyToProject = copy;
            return this;
        }

        /**
         * @param copy called with the name of the new scheme
         */
        public Builder<T> copyToIde(@RequiredUIAccess BiConsumer<T, String> copy) {
            myCopyToIde = copy;
            return this;
        }

        /**
         * @param duplicate called with the name of the new scheme
         */
        public Builder<T> duplicate(Predicate<T> can, @RequiredUIAccess BiConsumer<T, String> duplicate) {
            myCanDuplicate = can;
            myDuplicate = duplicate;
            return this;
        }

        public Builder<T> rename(Predicate<T> can, @RequiredUIAccess BiConsumer<T, String> rename) {
            myCanRename = can;
            myRename = rename;
            return this;
        }

        /**
         * @param can     whether the scheme has defaults
         * @param changed whether it differs from them
         */
        public Builder<T> reset(Predicate<T> can, Predicate<T> changed, @RequiredUIAccess Consumer<T> reset) {
            myCanReset = can;
            myChanged = changed;
            myReset = reset;
            return this;
        }

        public Builder<T> delete(Predicate<T> can, @RequiredUIAccess Consumer<T> delete) {
            myCanDelete = can;
            myDelete = delete;
            return this;
        }

        public Builder<T> otherActions(Function<T, List<AnAction>> actions) {
            myOtherActions = actions;
            return this;
        }

        private boolean hasActions() {
            return myReplaceInProject != null || myCopyToProject != null || myCopyToIde != null || myDuplicate != null
                || myRename != null || myReset != null || myDelete != null || myOtherActions != null;
        }

        @RequiredUIAccess
        public SchemeBar<T> build() {
            return new SchemeBar<>(this);
        }
    }

    /**
     * @param selected gives {@code null} only while there is nothing to select
     * @param select   called when the user has chosen another scheme
     */
    public static <T> Builder<T> builder(
        Supplier<? extends List<? extends T>> schemes,
        Supplier<? extends @Nullable T> selected,
        Function<T, LocalizeValue> name,
        @RequiredUIAccess Consumer<T> select
    ) {
        return new Builder<>(schemes, selected, name, select);
    }

    private final Builder<T> myParts;

    private final MutableFlatDataModel<T> myModel = FlatDataModel.of(List.of());
    private final ComboBox<T> mySchemeBox = ComboBox.create(myModel);
    private final HorizontalLayout myLayout = HorizontalLayout.create(Space.MEDIUM);

    private boolean myUpdating;

    @RequiredUIAccess
    private SchemeBar(Builder<T> parts) {
        myParts = parts;

        mySchemeBox.setRenderer((presentation, item) -> {
            T scheme = item.getValue();
            if (scheme == null) {
                return;
            }

            presentation.append(
                parts.myName.apply(scheme),
                parts.myBuiltIn.test(scheme) ? TextAttribute.REGULAR_BOLD : TextAttribute.REGULAR
            );
            if (parts.myProjectNote.isNotEmpty() && parts.myProject.test(scheme)) {
                presentation.append(LocalizeValue.space(), TextAttribute.GRAYED);
                presentation.append(parts.myProjectNote, TextAttribute.GRAYED);
            }
        });
        mySchemeBox.addValueListener(event -> {
            T scheme = event.getValue();
            if (!myUpdating && scheme != null) {
                parts.mySelect.accept(scheme);
            }
        });

        if (parts.hasActions()) {
            Button menuButton = Button.create(LocalizeValue.empty());
            menuButton.setIcon(PlatformIconGroup.generalGearplain());
            menuButton.addStyle(ButtonStyle.INPLACE);
            menuButton.setToolTipText(UILocalize.schemeBarActions());
            menuButton.addClickListener(this::showMenu);
            mySchemeBox.setSuffixComponent(menuButton);
        }

        Label label = Label.create(parts.myLabel);
        label.setTarget(mySchemeBox);
        myLayout.add(label);
        myLayout.add(mySchemeBox);

        update();
    }

    @Override
    @RequiredUIAccess
    public HorizontalLayout getComponent() {
        return myLayout;
    }

    /**
     * Shows the schemes and the selection of the page again. The page is not told about it.
     */
    @RequiredUIAccess
    public void update() {
        myUpdating = true;
        try {
            myModel.replaceAll(List.copyOf(myParts.mySchemes.get()));
            T selected = myParts.mySelected.get();
            if (selected != null) {
                mySchemeBox.setValue(selected, false);
            }
        }
        finally {
            myUpdating = false;
        }
    }

    @RequiredUIAccess
    private void showMenu(ClickEvent event) {
        T scheme = myParts.mySelected.get();
        if (scheme == null) {
            return;
        }

        JBPopupFactory.getInstance().createActionGroupPopup(
            null,
            createActions(scheme),
            DataManager.getInstance().getDataContext(event.getComponent()),
            JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
            true
        ).showBy(event);
    }

    public ActionGroup createActions(T scheme) {
        Builder<T> parts = myParts;
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();

        boolean inProject = parts.myProject.test(scheme);
        if (parts.myReplaceInProject != null && !inProject) {
            group.add(action(UILocalize.schemeActionCopyToProject(), () -> replaceInProject(scheme, parts.myReplaceInProject)));
        }
        if (parts.myCopyToProject != null && !inProject) {
            group.add(action(UILocalize.schemeActionCopyToProject(), () -> copyWithName(scheme, parts.myCopyToProject)));
        }
        if (parts.myCopyToIde != null && inProject) {
            group.add(action(UILocalize.schemeActionCopyToIde(), () -> copyWithName(scheme, parts.myCopyToIde)));
        }
        if (parts.myDuplicate != null && parts.myCanDuplicate.test(scheme)) {
            group.add(action(UILocalize.schemeActionDuplicate(), () -> copyWithName(scheme, parts.myDuplicate)));
        }
        if (parts.myRename != null && parts.myCanRename.test(scheme)) {
            group.add(action(UILocalize.schemeActionRename(), () -> rename(scheme, parts.myRename)));
        }
        if (parts.myReset != null && parts.myCanReset.test(scheme) && parts.myChanged.test(scheme)) {
            group.add(action(UILocalize.schemeActionRestoreDefaults(), () -> reset(scheme, parts.myReset)));
        }
        if (parts.myDelete != null && parts.myCanDelete.test(scheme)) {
            group.add(action(UILocalize.schemeActionDelete(), () -> delete(scheme, parts.myDelete)));
        }

        List<AnAction> otherActions = parts.myOtherActions == null ? List.of() : parts.myOtherActions.apply(scheme);
        if (!otherActions.isEmpty()) {
            group.addSeparator();
            otherActions.forEach(group::add);
        }
        return group.build();
    }

    private static AnAction action(LocalizeValue text, @RequiredUIAccess Runnable runnable) {
        return DumbAwareAction.create(text, event -> runnable.run());
    }

    private String getName(T scheme) {
        return myParts.myName.apply(scheme).get();
    }

    /**
     * Names which differ in the case only would end up in the same file on some systems.
     */
    public boolean isNameInUse(String name) {
        for (T scheme : myParts.mySchemes.get()) {
            if (name.equalsIgnoreCase(getName(scheme))) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return the name itself if it is free
     */
    public String createFreeName(String name) {
        String result = name;
        for (int i = 2; isNameInUse(result); i++) {
            result = name + " " + i;
        }
        return result;
    }

    @RequiredUIAccess
    private void copyWithName(T scheme, BiConsumer<T, String> copy) {
        askName(
            UILocalize.schemeCopyTitle(),
            createFreeName(UILocalize.schemeCopyName(getName(scheme)).get()),
            null,
            name -> copy.accept(scheme, name)
        );
    }

    @RequiredUIAccess
    private void rename(T scheme, BiConsumer<T, String> rename) {
        String oldName = getName(scheme);
        askName(
            UILocalize.schemeRenameTitle(),
            oldName,
            oldName,
            name -> {
                if (!name.equals(oldName)) {
                    rename.accept(scheme, name);
                }
            }
        );
    }

    @RequiredUIAccess
    private void askName(LocalizeValue title, String initialName, @Nullable String ownName, Consumer<String> consumer) {
        InputBoxBuilder.text()
            .title(title)
            .text(UILocalize.schemeNameLabel())
            .value(initialName)
            .validator(value -> checkName(StringUtil.notNullize(value).trim(), ownName))
            .showAsync(myLayout)
            .whenCompleteAsync((name, error) -> {
                if (error == null && name != null) {
                    consumer.accept(name.trim());
                }
            }, UIAccess.current());
    }

    private @Nullable InputProblem checkName(String name, @Nullable String ownName) {
        if (name.isEmpty()) {
            return InputProblem.error(UILocalize.schemeNameEmpty());
        }
        if (!name.equalsIgnoreCase(ownName) && isNameInUse(name)) {
            return InputProblem.error(UILocalize.schemeNameInUse());
        }
        return null;
    }

    @RequiredUIAccess
    private void replaceInProject(T scheme, Consumer<T> replace) {
        confirm(
            UILocalize.schemeCopyToProjectTitle(),
            UILocalize.schemeCopyToProjectConfirm(getName(scheme)),
            () -> replace.accept(scheme)
        );
    }

    @RequiredUIAccess
    private void reset(T scheme, Consumer<T> reset) {
        confirm(UILocalize.schemeRestoreTitle(), UILocalize.schemeRestoreConfirm(getName(scheme)), () -> reset.accept(scheme));
    }

    @RequiredUIAccess
    private void delete(T scheme, Consumer<T> delete) {
        confirm(UILocalize.schemeDeleteTitle(), UILocalize.schemeDeleteConfirm(getName(scheme)), () -> delete.accept(scheme));
    }

    @RequiredUIAccess
    private void confirm(LocalizeValue title, LocalizeValue text, @RequiredUIAccess Runnable runnable) {
        MessageBoxes.yesNo()
            .asWarning()
            .title(title)
            .text(text)
            .showAsync(myLayout)
            .whenCompleteAsync((confirmed, error) -> {
                if (error == null && Boolean.TRUE.equals(confirmed)) {
                    runnable.run();
                }
            }, UIAccess.current());
    }
}
