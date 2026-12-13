// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.impl.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.util.registry.Registry;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.diff.util.Range;
import consulo.project.Project;
import consulo.ui.ModalityState;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.versionControlSystem.change.InvokeAfterUpdateMode;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
@State(name = "LineStatusTrackerManager", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public class PartialLineStatusTrackerManagerState implements PersistentStateComponent<Element> {
    private static final int DISABLED_FILES_THRESHOLD = 20;

    private static final String NODE_PARTIAL_FILE = "file";
    private static final String ATT_PATH = "path";

    private static final String NODE_VCS = "vcs";
    private static final String NODE_CURRENT = "current";
    private static final String ATT_CONTENT = "content";

    private static final String NODE_RANGES = "ranges";
    private static final String NODE_RANGE = "range";
    private static final String ATT_START_1 = "start1";
    private static final String ATT_END_1 = "end1";
    private static final String ATT_START_2 = "start2";
    private static final String ATT_END_2 = "end2";
    private static final String ATT_CHANGELIST_ID = "changelist";

    private final Project myProject;

    private List<ChangelistsLocalLineStatusTracker.State> myStoredFileStates = List.of();
    private boolean myWasLoaded = false;

    @Inject
    public PartialLineStatusTrackerManagerState(Project project) {
        myProject = project;
    }

    @Override
    public Element getState() {
        Element element = new Element("state");

        boolean areChangeListsEnabled = ChangeListManager.getInstance(myProject).areChangeListsEnabled();
        List<? extends ChangelistsLocalLineStatusTracker.State> fileStates;
        if (areChangeListsEnabled) {
            fileStates = LineStatusTrackerManager.getInstanceImpl(myProject).collectPartiallyChangedFilesStates();
        }
        else if (myStoredFileStates.size() < DISABLED_FILES_THRESHOLD) {
            fileStates = myStoredFileStates;
        }
        else {
            fileStates = List.of();
        }
        for (ChangelistsLocalLineStatusTracker.State state : fileStates) {
            element.addContent(writePartialFileState(state));
        }

        return element;
    }

    @Override
    public void loadState(Element element) {
        if (myWasLoaded) {
            return;
        }
        myStoredFileStates = parseStates(element);
    }

    private List<ChangelistsLocalLineStatusTracker.State> getStatesAndClear() {
        List<ChangelistsLocalLineStatusTracker.State> result = myStoredFileStates;
        myStoredFileStates = List.of();
        myWasLoaded = true;
        return result;
    }

    static void restoreState(Project project) {
        if (!ChangeListManager.getInstance(project).areChangeListsEnabled()) {
            return;
        }

        List<ChangelistsLocalLineStatusTracker.State> fileStates = project.getInstance(PartialLineStatusTrackerManagerState.class).getStatesAndClear();
        if (fileStates.isEmpty()) {
            return;
        }

        ChangeListManager.getInstance(project).invokeAfterUpdate(
            () -> LineStatusTrackerManager.getInstanceImpl(project).restoreTrackersForPartiallyChangedFiles(fileStates),
            InvokeAfterUpdateMode.SILENT,
            "",
            ModalityState.nonModal()
        );
    }

    static void saveCurrentState(Project project, List<ChangelistsLocalLineStatusTracker.State> fileStates) {
        PartialLineStatusTrackerManagerState stateService = project.getInstance(PartialLineStatusTrackerManagerState.class);
        stateService.myStoredFileStates = fileStates;
    }

    private static List<ChangelistsLocalLineStatusTracker.State> parseStates(Element element) {
        List<ChangelistsLocalLineStatusTracker.State> fileStates = new ArrayList<>();
        for (Element node : element.getChildren(NODE_PARTIAL_FILE)) {
            ChangelistsLocalLineStatusTracker.State state = readPartialFileState(node);
            if (state != null) {
                fileStates.add(state);
            }
        }
        return fileStates;
    }

    private static Element writePartialFileState(ChangelistsLocalLineStatusTracker.State state) {
        Element element = new Element(NODE_PARTIAL_FILE);
        element.setAttribute(ATT_PATH, state.virtualFile().getPath());

        if (state instanceof ChangelistsLocalLineStatusTracker.FullState fullState &&
            Registry.is("vcs.enable.partial.changelists.persist.file.contents", false)) {
            // TODO: should not be stored in workspace.xml; Project.getProjectCachePath ?
            element.addContent(new Element(NODE_VCS).setAttribute(ATT_CONTENT, XmlStringUtil.escapeIllegalXmlChars(fullState.vcsContent())));
            element.addContent(new Element(NODE_CURRENT).setAttribute(ATT_CONTENT, XmlStringUtil.escapeIllegalXmlChars(fullState.currentContent())));
        }

        Element rangesNode = new Element(NODE_RANGES);
        for (ChangelistsLocalLineStatusTracker.RangeState it : state.ranges()) {
            rangesNode.addContent(writeRangeState(it));
        }
        element.addContent(rangesNode);

        return element;
    }

    private static ChangelistsLocalLineStatusTracker.@Nullable State readPartialFileState(Element element) {
        String path = element.getAttributeValue(ATT_PATH);
        if (path == null) {
            return null;
        }
        VirtualFile virtualFile = LocalFileSystem.getInstance().findFileByPath(path);
        if (virtualFile == null) {
            return null;
        }

        Element vcsNode = element.getChild(NODE_VCS);
        Element currentNode = element.getChild(NODE_CURRENT);
        String vcsContent = vcsNode != null ? vcsNode.getAttributeValue(ATT_CONTENT) : null;
        String currentContent = currentNode != null ? currentNode.getAttributeValue(ATT_CONTENT) : null;

        List<ChangelistsLocalLineStatusTracker.RangeState> rangeStates = new ArrayList<>();

        Element rangesNode = element.getChild(NODE_RANGES);
        if (rangesNode == null) {
            return null;
        }
        for (Element node : rangesNode.getChildren(NODE_RANGE)) {
            ChangelistsLocalLineStatusTracker.RangeState rangeState = readRangeState(node);
            if (rangeState == null) {
                return null;
            }
            rangeStates.add(rangeState);
        }

        if (vcsContent != null && currentContent != null) {
            return new ChangelistsLocalLineStatusTracker.FullState(virtualFile, rangeStates,
                XmlStringUtil.unescapeIllegalXmlChars(vcsContent),
                XmlStringUtil.unescapeIllegalXmlChars(currentContent));
        }
        else {
            return new ChangelistsLocalLineStatusTracker.State(virtualFile, rangeStates);
        }
    }

    private static Element writeRangeState(ChangelistsLocalLineStatusTracker.RangeState range) {
        return new Element(NODE_RANGE)
            .setAttribute(ATT_START_1, Integer.toString(range.range().start1()))
            .setAttribute(ATT_END_1, Integer.toString(range.range().end1()))
            .setAttribute(ATT_START_2, Integer.toString(range.range().start2()))
            .setAttribute(ATT_END_2, Integer.toString(range.range().end2()))
            .setAttribute(ATT_CHANGELIST_ID, range.changelistId());
    }

    private static ChangelistsLocalLineStatusTracker.@Nullable RangeState readRangeState(Element node) {
        Integer start1 = parseInt(node.getAttributeValue(ATT_START_1));
        Integer end1 = parseInt(node.getAttributeValue(ATT_END_1));
        Integer start2 = parseInt(node.getAttributeValue(ATT_START_2));
        Integer end2 = parseInt(node.getAttributeValue(ATT_END_2));
        String changelistId = node.getAttributeValue(ATT_CHANGELIST_ID);
        if (start1 == null || end1 == null || start2 == null || end2 == null || changelistId == null) {
            return null;
        }
        return new ChangelistsLocalLineStatusTracker.RangeState(new Range(start1, end1, start2, end2), changelistId);
    }

    private static @Nullable Integer parseInt(@Nullable String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        }
        catch (NumberFormatException e) {
            return null;
        }
    }
}
