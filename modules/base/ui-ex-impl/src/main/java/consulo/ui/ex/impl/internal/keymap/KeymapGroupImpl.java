/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.ui.ex.impl.internal.keymap;

import consulo.ui.ex.action.QuickList;
import consulo.localize.LocalizeValue;
import consulo.ui.ex.action.*;
import consulo.ui.ex.internal.ActionStubBase;
import consulo.ui.ex.keymap.KeymapGroup;
import consulo.ui.ex.keymap.KeymapGroupFactory;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.image.Image;
import consulo.ui.util.TextWithMnemonic;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * @author anna
 * @since 2005-03-18
 */
public class KeymapGroupImpl implements KeymapGroup {
    private static class BuilderBase {
        protected final KeymapGroupFactory myKeymapGroupFactory;
        
        protected final ActionManager myActionManager;

        private BuilderBase(KeymapGroupFactory keymapGroupFactory, ActionManager actionManager) {
            myKeymapGroupFactory = keymapGroupFactory;
            myActionManager = actionManager;
        }
    }

    public static class BuilderImpl extends BuilderBase implements Builder {
        public BuilderImpl(KeymapGroupFactory keymapGroupFactory, ActionManager actionManager) {
            super(keymapGroupFactory, actionManager);
        }

        @Override
        public CreatingBuilder root(LocalizeValue name) {
            return new CreatingBuilderImpl(myKeymapGroupFactory, myActionManager, myKeymapGroupFactory.createGroup(name));
        }

        @Override
        public CreatingBuilder root(LocalizeValue name, Image icon) {
            return new CreatingBuilderImpl(myKeymapGroupFactory, myActionManager, myKeymapGroupFactory.createGroup(name, icon));
        }

        @Override
        public CreatingBuilder root(LocalizeValue name, String id, Image icon) {
            return new CreatingBuilderImpl(myKeymapGroupFactory, myActionManager, myKeymapGroupFactory.createGroup(name, id, icon));
        }
    }

    public static class CreatingBuilderImpl extends BuilderBase implements CreatingBuilder {
        private final KeymapGroup myKeymapGroup;
        
        private Predicate<AnAction> myFilter = action -> true;

        private CompletableFuture<?> myChain = CompletableFuture.completedFuture(null);

        public CreatingBuilderImpl(KeymapGroupFactory keymapGroupFactory, ActionManager actionManager, KeymapGroup keymapGroup) {
            super(keymapGroupFactory, actionManager);
            myKeymapGroup = keymapGroup;
        }

        @Override
        public CreatingBuilder filter(@Nullable Predicate<AnAction> filter) {
            myFilter = filter != null ? filter : action -> true;
            return this;
        }

        @Override
        public CreatingBuilder addGroup(String groupId) {
            return addGroup(groupId, false);
        }

        @Override
        public CreatingBuilder addGroup(String groupId, boolean forceNonPopup) {
            append(() -> getActionsAsync((ActionGroup) myActionManager.getActionOrStub(groupId))
                .thenCompose(actions -> addActionsAsync(actions, forceNonPopup)));
            return this;
        }

        @Override
        public CreatingBuilder addAction(AnAction action, boolean forceNonPopup) {
            append(() -> addActionAsync(action, forceNonPopup));
            return this;
        }

        @Override
        public CompletableFuture<KeymapGroup> build() {
            return myChain.thenApply(ignored -> {
                myKeymapGroup.normalizeSeparators();
                return myKeymapGroup;
            });
        }

        private void append(Supplier<CompletableFuture<?>> stage) {
            myChain = myChain.thenCompose(ignored -> stage.get());
        }

        private CompletableFuture<?> addActionsAsync(List<AnAction> actions, boolean forceNonPopup) {
            CompletableFuture<?> chain = CompletableFuture.completedFuture(null);
            for (AnAction action : actions) {
                chain = chain.thenCompose(ignored -> addActionAsync(action, forceNonPopup));
            }
            return chain;
        }

        private CompletableFuture<?> addActionAsync(AnAction action, boolean forceNonPopup) {
            if (action instanceof ActionGroup group) {
                if (forceNonPopup) {
                    return getActionsAsync(group).thenCompose(actions -> addActionsAsync(actions, true));
                }

                return KeymapUtil.createGroupAsync(group, false, myFilter).thenAccept(subGroup -> {
                    if (subGroup.getSize() > 0) {
                        myKeymapGroup.addGroup(subGroup);
                    }
                });
            }

            if (action instanceof AnSeparator) {
                myKeymapGroup.addSeparator();
            }
            else if (myFilter.test(action)) {
                String id = action instanceof ActionStubBase actionStubBase
                    ? actionStubBase.getId()
                    : ActionManager.getInstance().getId(action);
                myKeymapGroup.addActionId(id);
            }
            return CompletableFuture.completedFuture(null);
        }

        private static CompletableFuture<List<AnAction>> getActionsAsync(ActionGroup group) {
            return KeymapUtil.getChildrenAsync(group);
        }
    }

    private KeymapGroupImpl myParent;
    
    private final LocalizeValue myName;
    private String myId;
    private final Image myIcon;
    /**
     * KeymapGroupImpl or action id (String) or Separator or QuickList
     */
    private final List<Object> myChildren = new ArrayList<>();

    private final Set<String> myIds = new HashSet<>();

    public KeymapGroupImpl(LocalizeValue name) {
        this(name, null);
    }

    public KeymapGroupImpl(LocalizeValue name, Image icon) {
        this(name, null, icon);
    }

    public KeymapGroupImpl(LocalizeValue name, String id, Image icon) {
        myName = name;
        myId = id;
        myIcon = icon;
    }

    @Deprecated
    public KeymapGroupImpl(String name) {
        this(LocalizeValue.ofNullable(name));
    }

    @Deprecated
    public KeymapGroupImpl(String name, Image icon) {
        this(LocalizeValue.ofNullable(name), icon);
    }

    @Deprecated
    public KeymapGroupImpl(String name, String id, Image icon) {
        this(LocalizeValue.ofNullable(name), id, icon);
    }

    public String getName() {
        return myName.get();
    }

    /**
     * The name to show. {@link #getName()} may carry a mnemonic, and stays as it is since the saved customizations name
     * the groups by it.
     */
    public String getPresentableName() {
        return TextWithMnemonic.parse(StringUtil.notNullize(getName())).getText();
    }

    public Image getIcon() {
        return myIcon;
    }

    public String getId() {
        return myId;
    }

    @Override
    public void addActionId(String id) {
        myChildren.add(id);
    }

    public void addQuickList(QuickList list) {
        myChildren.add(list);
    }

    @Override
    public void addGroup(KeymapGroup keymapGroup) {
        KeymapGroupImpl group = (KeymapGroupImpl)keymapGroup;
        myChildren.add(group);
        group.myParent = this;
    }

    @Override
    public void addSeparator() {
        myChildren.add(AnSeparator.getInstance());
    }

    public @Nullable KeymapGroupImpl getParent() {
        return myParent;
    }

    public void insertChild(int index, Object child) {
        myChildren.add(index, child);
        if (child instanceof KeymapGroupImpl group) {
            group.myParent = this;
        }
    }

    public Object removeChild(int index) {
        Object child = myChildren.remove(index);
        if (child instanceof KeymapGroupImpl group && group.myParent == this) {
            group.myParent = null;
        }
        return child;
    }

    public KeymapGroupImpl copy() {
        KeymapGroupImpl copy = new KeymapGroupImpl(myName, myId, myIcon);
        for (Object child : myChildren) {
            copy.insertChild(copy.myChildren.size(), child instanceof KeymapGroupImpl group ? group.copy() : child);
        }
        return copy;
    }

    public boolean containsId(String id) {
        return myIds.contains(id);
    }

    public Set<String> initIds() {
        for (Object child : myChildren) {
            if (child instanceof String actionId) {
                myIds.add(actionId);
            }
            else if (child instanceof QuickList quickList) {
                myIds.add(quickList.getActionId());
            }
            else if (child instanceof KeymapGroupImpl group) {
                myIds.addAll(group.initIds());
            }
        }
        return myIds;
    }

    @Override
    public List<Object> getChildren() {
        return myChildren;
    }

    @Override
    public int getSize() {
        return myChildren.size();
    }

    @Override
    public void normalizeSeparators() {
        while (myChildren.size() > 0 && myChildren.get(0) instanceof AnSeparator) {
            myChildren.remove(0);
        }

        while (myChildren.size() > 0 && myChildren.get(myChildren.size() - 1) instanceof AnSeparator) {
            myChildren.remove(myChildren.size() - 1);
        }

        for (int i = 1; i < myChildren.size() - 1; i++) {
            if (myChildren.get(i) instanceof AnSeparator && myChildren.get(i + 1) instanceof AnSeparator) {
                myChildren.remove(i);
                i--;
            }
        }
    }

    @Override
    public String getActionQualifiedPath(String id, boolean presentable) {
        KeymapGroupImpl cur = myParent;
        StringBuilder answer = new StringBuilder();

        while (cur != null && !cur.isRoot()) {
            answer.insert(0, (presentable ? cur.getPresentableName() : cur.getId()) + " | ");

            cur = cur.myParent;
        }

        String suffix = calcActionQualifiedPath(id, presentable);
        if (StringUtil.isEmpty(suffix)) {
            return null;
        }

        answer.append(suffix);

        return answer.toString();
    }

    private String calcActionQualifiedPath(String id, boolean presentable) {
        String name = presentable ? getPresentableName() : getName();
        for (Object child : myChildren) {
            if (child instanceof QuickList quickList) {
                child = quickList.getActionId();
            }
            if (child instanceof String actionId) {
                if (id.equals(actionId)) {
                    AnAction action = ActionManager.getInstance().getActionOrStub(id);
                    String path;
                    if (action != null) {
                        path = action.getTemplatePresentation().getText();
                    }
                    else {
                        path = id;
                    }
                    return !isRoot() ? name + " | " + path : path;
                }
            }
            else if (child instanceof KeymapGroupImpl group) {
                String path = group.calcActionQualifiedPath(id, presentable);
                if (path != null) {
                    return !isRoot() ? name + " | " + path : path;
                }
            }
        }
        return null;
    }

    public boolean isRoot() {
        return myParent == null;
    }

    public String getQualifiedPath() {
        StringBuilder path = new StringBuilder(64);
        KeymapGroupImpl group = this;
        while (group != null && !group.isRoot()) {
            if (path.length() > 0) {
                path.insert(0, " | ");
            }
            path.insert(0, group.getName());
            group = group.myParent;
        }
        return path.toString();
    }

    @Override
    public void addAll(KeymapGroup group) {
        for (Object o : group.getChildren()) {
            switch (o) {
                case String actionId -> addActionId(actionId);
                case QuickList quickList -> addQuickList(quickList);
                case KeymapGroupImpl subGroup -> addGroup(subGroup);
                case AnSeparator separator -> addSeparator();
                default -> {
                }
            }
        }
    }

    public ActionGroup constructActionGroup(boolean popup) {
        ActionManager actionManager = ActionManager.getInstance();
        DefaultActionGroup group = new DefaultActionGroup(getName(), popup);
        AnAction groupToRestorePresentation = null;
        if (getName() != null) {
            groupToRestorePresentation = actionManager.getAction(getName());
        }
        else if (getId() != null) {
            groupToRestorePresentation = actionManager.getAction(getId());
        }
        if (groupToRestorePresentation != null) {
            group.copyFrom(groupToRestorePresentation);
        }
        for (Object o : myChildren) {
            switch (o) {
                case String actionId -> group.add(actionManager.getAction(actionId));
                case AnSeparator separator -> group.addSeparator();
                case KeymapGroupImpl keymapGroup -> group.add(keymapGroup.constructActionGroup(popup));
                default -> {
                }
            }
        }
        return group;
    }

    @Override
    public boolean equals(@Nullable Object object) {
        if (object == this) {
            return true;
        }
        if (!(object instanceof KeymapGroupImpl that)) {
            return false;
        }
        if (getName() != null && that.getName() != null) {
            return that.getName().equals(getName());
        }
        List<Object> thisChildren = getChildren(), thatChildren = that.getChildren();
        if (thisChildren != null && thatChildren != null) {
            int size = thisChildren.size();
            if (size != thatChildren.size()) {
                return false;
            }

            for (int i = 0; i < size; i++) {
                if (!thisChildren.get(i).equals(thatChildren.get(i))) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getName());
    }

    @Override
    public String toString() {
        return getName();
    }
}
