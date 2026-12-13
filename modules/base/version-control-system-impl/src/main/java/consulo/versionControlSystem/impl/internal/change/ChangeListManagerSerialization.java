// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import consulo.util.jdom.JDOMUtil;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.ContentRevision;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.util.VcsUtil;
import org.jdom.Element;
import org.jdom.Verifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ChangeListManagerSerialization {
    private static final int DISABLED_CHANGES_THRESHOLD = 100;

    private static final String ATT_ID = "id";
    private static final String ATT_NAME = "name";
    private static final String ATT_COMMENT = "comment";
    private static final String ATT_DEFAULT = "default";
    private static final String ATT_READONLY = "readonly";
    private static final String ATT_VALUE_TRUE = "true";
    private static final String ATT_CHANGE_TYPE = "type";
    private static final String ATT_CHANGE_BEFORE_PATH = "beforePath";
    private static final String ATT_CHANGE_AFTER_PATH = "afterPath";
    private static final String ATT_CHANGE_BEFORE_PATH_ESCAPED = "beforePathEscaped";
    private static final String ATT_CHANGE_AFTER_PATH_ESCAPED = "afterPathEscaped";
    private static final String ATT_CHANGE_BEFORE_PATH_IS_DIR = "beforeDir";
    private static final String ATT_CHANGE_AFTER_PATH_IS_DIR = "afterDir";
    private static final String NODE_LIST = "list";
    private static final String NODE_CHANGE = "change";

    private ChangeListManagerSerialization() {
    }

    static void writeExternal(Element element, @Nullable List<? extends LocalChangeList> changeLists, boolean areChangeListsEnabled) {
        if (changeLists == null) {
            return;
        }
        for (LocalChangeList list : changeLists) {
            element.addContent(writeChangeList(list, areChangeListsEnabled));
        }
    }

    static List<LocalChangeListImpl> readExternal(Element element, Project project) {
        List<LocalChangeListImpl> lists = new ArrayList<>();
        for (Element listNode : element.getChildren(NODE_LIST)) {
            lists.add(readChangeList(listNode, project));
        }
        return new ArrayList<>(removeDuplicatedLists(lists));
    }

    private static Collection<LocalChangeListImpl> removeDuplicatedLists(List<LocalChangeListImpl> lists) {
        // workaround for loading incorrect settings (with duplicate changelist names)

        boolean hasDefault = false;
        Map<String, LocalChangeListImpl> map = new HashMap<>();

        for (LocalChangeListImpl readList : lists) {
            LocalChangeListImpl list = readList;
            if (list.isDefault() && hasDefault) {
                list = new LocalChangeListImpl.Builder(list).setDefault(false).build();
            }
            hasDefault |= list.isDefault();

            LocalChangeListImpl otherList = map.get(list.getName());
            if (otherList != null) {
                list = new LocalChangeListImpl.Builder(otherList)
                    .setChanges(ContainerUtil.union(list.getChanges(), otherList.getChanges()))
                    .setDefault(list.isDefault() || otherList.isDefault())
                    .build();
            }

            map.put(list.getName(), list);
        }
        return map.values();
    }

    private static Element writeChangeList(LocalChangeList list, boolean areChangeListsEnabled) {
        Element listNode = new Element(NODE_LIST);

        if (list.isDefault()) {
            listNode.setAttribute(ATT_DEFAULT, ATT_VALUE_TRUE);
        }
        if (list.isReadOnly()) {
            listNode.setAttribute(ATT_READONLY, ATT_VALUE_TRUE);
        }

        listNode.setAttribute(ATT_ID, list.getId());
        listNode.setAttribute(ATT_NAME, list.getName());
        String comment = list.getComment();
        if (comment != null) {
            listNode.setAttribute(ATT_COMMENT, comment);
        }

        Collection<Change> changes = list.getChanges();
        if (areChangeListsEnabled || changes.size() < DISABLED_CHANGES_THRESHOLD) {
            List<Change> sortedChanges = ContainerUtil.sorted(changes, new ChangeComparator());
            for (Change change : sortedChanges) {
                listNode.addContent(writeChange(change));
            }
        }

        return listNode;
    }

    private static class ChangeComparator implements Comparator<Change> {
        @Override
        public int compare(Change o1, Change o2) {
            ContentRevision bRev1 = o1.getBeforeRevision();
            ContentRevision bRev2 = o2.getBeforeRevision();
            int delta = compareRevisions(bRev1, bRev2);
            if (delta != 0) {
                return delta;
            }

            ContentRevision aRev1 = o1.getAfterRevision();
            ContentRevision aRev2 = o2.getAfterRevision();
            return compareRevisions(aRev1, aRev2);
        }

        private static int compareRevisions(@Nullable ContentRevision bRev1, @Nullable ContentRevision bRev2) {
            if (bRev1 == null && bRev2 == null) {
                return 0;
            }
            if (bRev1 == null) {
                return -1;
            }
            if (bRev2 == null) {
                return 1;
            }
            String path1 = bRev1.getFile().getPath();
            String path2 = bRev2.getFile().getPath();
            return path1.compareTo(path2);
        }
    }

    private static LocalChangeListImpl readChangeList(Element listNode, Project project) {
        String id = listNode.getAttributeValue(ATT_ID);
        String name = StringUtil.notNullize(listNode.getAttributeValue(ATT_NAME), LocalChangeList.getDefaultName());
        String comment = StringUtil.notNullize(listNode.getAttributeValue(ATT_COMMENT));
        boolean isDefault = ATT_VALUE_TRUE.equals(listNode.getAttributeValue(ATT_DEFAULT));
        boolean isReadOnly = ATT_VALUE_TRUE.equals(listNode.getAttributeValue(ATT_READONLY));

        List<Change> changes = new ArrayList<>();
        for (Element changeNode : listNode.getChildren(NODE_CHANGE)) {
            changes.add(readChange(changeNode));
        }

        return new LocalChangeListImpl.Builder(project, name)
            .setId(id)
            .setComment(comment)
            .setChanges(changes)
            .setDefault(isDefault)
            .setReadOnly(isReadOnly)
            .build();
    }

    public static Element writeChange(Change change) {
        Element changeNode = new Element(NODE_CHANGE);
        changeNode.setAttribute(ATT_CHANGE_TYPE, change.getType().name());
        writeContentRevision(changeNode, change.getBeforeRevision(), RevisionSide.BEFORE);
        writeContentRevision(changeNode, change.getAfterRevision(), RevisionSide.AFTER);
        return changeNode;
    }

    public static Change readChange(Element changeNode) {
        FakeRevision bRev = readContentRevision(changeNode, RevisionSide.BEFORE);
        FakeRevision aRev = readContentRevision(changeNode, RevisionSide.AFTER);
        return new Change(bRev, aRev);
    }

    private static void writeContentRevision(Element changeNode, @Nullable ContentRevision rev, RevisionSide side) {
        if (rev == null) {
            return;
        }
        FilePath filePath = rev.getFile();
        String path = filePath.getPath();
        if (hasIllegalXmlChars(path)) {
            changeNode.setAttribute(side.getPathKey(), JDOMUtil.removeControlChars(path));
            changeNode.setAttribute(side.getEscapedPathKey(), XmlStringUtil.escapeIllegalXmlChars(path));
        }
        else {
            changeNode.setAttribute(side.getPathKey(), path);
        }
        changeNode.setAttribute(side.getIsDirKey(), String.valueOf(filePath.isDirectory()));
    }

    private static @Nullable FakeRevision readContentRevision(Element changeNode, RevisionSide side) {
        String plainPath = changeNode.getAttributeValue(side.getPathKey());
        String escapedPath = changeNode.getAttributeValue(side.getEscapedPathKey());
        String path = escapedPath != null ? XmlStringUtil.unescapeIllegalXmlChars(escapedPath) : plainPath;
        String isDirValue = changeNode.getAttributeValue(side.getIsDirKey());
        if (StringUtil.isEmpty(path)) {
            return null;
        }

        boolean isDirectory = isDirValue != null && Boolean.parseBoolean(isDirValue);
        FilePath filePath = VcsUtil.getFilePath(path, isDirectory);
        return new FakeRevision(filePath);
    }

    private enum RevisionSide {
        BEFORE(ATT_CHANGE_BEFORE_PATH, ATT_CHANGE_BEFORE_PATH_ESCAPED, ATT_CHANGE_BEFORE_PATH_IS_DIR),
        AFTER(ATT_CHANGE_AFTER_PATH, ATT_CHANGE_AFTER_PATH_ESCAPED, ATT_CHANGE_AFTER_PATH_IS_DIR);

        private final String myPathKey;
        private final String myEscapedPathKey;
        private final String myIsDirKey;

        RevisionSide(String pathKey, String escapedPathKey, String isDirKey) {
            myPathKey = pathKey;
            myEscapedPathKey = escapedPathKey;
            myIsDirKey = isDirKey;
        }

        public String getPathKey() {
            return myPathKey;
        }

        String getEscapedPathKey() {
            return myEscapedPathKey;
        }

        public String getIsDirKey() {
            return myIsDirKey;
        }
    }

    private static boolean hasIllegalXmlChars(String text) {
        return text.chars().anyMatch(c -> !Verifier.isXMLCharacter(c));
    }
}
