// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.project.Project;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.LocalChangeList;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class LocalChangeListImpl extends LocalChangeList {
    private final Project myProject;
    private final String myId;
    private final String myName;
    private final String myComment;
    private final Set<? extends Change> myChanges;
    private final @Nullable Object myData;

    private final boolean myIsDefault;
    private final boolean myIsReadOnly;

    public static LocalChangeListImpl createEmptyChangeListImpl(Project project, String name, @Nullable String id) {
        return new Builder(project, name).setId(id).build();
    }

    public static String generateChangelistId() {
        return UUID.randomUUID().toString();
    }

    private LocalChangeListImpl(
        Project project,
        String id,
        String name,
        String comment,
        Set<? extends Change> changes,
        @Nullable Object data,
        boolean isDefault,
        boolean isReadOnly
    ) {
        myProject = project;
        myId = id;
        myName = name;
        myComment = comment;
        myChanges = changes;
        myData = data;
        myIsDefault = isDefault;
        myIsReadOnly = isReadOnly;
    }

    @Override
    public Set<Change> getChanges() {
        return Collections.unmodifiableSet(myChanges);
    }

    @Override
    public String getId() {
        return myId;
    }

    @Override
    public String getName() {
        return myName;
    }

    @Override
    public String getComment() {
        return myComment;
    }

    @Override
    public boolean isDefault() {
        return myIsDefault;
    }

    @Override
    public boolean isReadOnly() {
        return myIsReadOnly;
    }

    @Override
    public @Nullable Object getData() {
        return myData;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        LocalChangeListImpl list = (LocalChangeListImpl) o;
        return myName.equals(list.myName);
    }

    @Override
    public int hashCode() {
        return myName.hashCode();
    }

    @Override
    public String toString() {
        return myName;
    }

    @Override
    public LocalChangeListImpl copy() {
        return this;
    }

    public static class Builder {
        private final Project myProject;
        private final String myName;

        private @Nullable String myId;
        private String myComment = "";
        private Set<Change> myChanges = new HashSet<>();
        private @Nullable Object myData = null;
        private boolean myIsDefault = false;
        private boolean myIsReadOnly = false;

        public Builder(Project project, String name) {
            myProject = project;
            myName = name;
        }

        public Builder(LocalChangeListImpl list) {
            myProject = list.myProject;
            myId = list.myId;
            myName = list.myName;
            myComment = list.myComment;
            myChanges = new HashSet<>(list.myChanges);
            myData = list.myData;
            myIsDefault = list.myIsDefault;
            myIsReadOnly = list.myIsReadOnly;
        }

        public Builder setId(@Nullable String value) {
            myId = value;
            return this;
        }

        public Builder setComment(String value) {
            myComment = value;
            return this;
        }

        public Builder setChanges(Collection<? extends Change> changes) {
            myChanges.clear();
            myChanges.addAll(changes);
            return this;
        }

        public Builder setChangesCollection(Set<Change> changes) {
            myChanges = changes;
            return this;
        }

        public Builder setData(@Nullable Object value) {
            myData = value;
            return this;
        }

        public Builder setDefault(boolean value) {
            myIsDefault = value;
            return this;
        }

        public Builder setReadOnly(boolean value) {
            myIsReadOnly = value;
            return this;
        }

        public LocalChangeListImpl build() {
            String id = myId != null ? myId : generateChangelistId();
            return new LocalChangeListImpl(myProject, id, myName, myComment, myChanges, myData, myIsDefault, myIsReadOnly);
        }
    }
}
