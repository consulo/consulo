// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.project.ui.view.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.IndexNotReadyException;
import consulo.component.ProcessCanceledException;
import consulo.dataContext.DataSink;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Objects;

/**
 * This class is intended to combine all providers for batch usages.
 */
public final class CompoundTreeStructureProvider implements TreeStructureProvider {
    private static final Key<TreeStructureProvider> KEY = Key.create("TreeStructureProvider");
    private static final Logger LOG = Logger.getInstance(CompoundTreeStructureProvider.class);

    private final Project myProject;

    /**
     * @return a shared instance for the specified project
     */
    public static @Nullable TreeStructureProvider get(@Nullable Project project) {
        if (project == null || project.isDisposed() || project.isDefault()) {
            return null;
        }
        TreeStructureProvider provider = project.getUserData(KEY);
        if (provider != null) {
            return provider;
        }
        provider = new CompoundTreeStructureProvider(project);
        project.putUserData(KEY, provider);
        return provider;
    }

    private CompoundTreeStructureProvider(Project project) {
        myProject = project;
    }

    @Override
    @RequiredReadAction
    public Collection<AbstractTreeNode> modify(AbstractTreeNode parent, Collection<AbstractTreeNode> children, ViewSettings settings) {
        if (myProject.isDisposed()) {
            return children;
        }
        Collection<AbstractTreeNode> result = children;
        for (TreeStructureProvider provider : EP_NAME.getExtensionList(myProject)) {
            try {
                result = provider.modify(parent, result, settings);
                if (result.stream().anyMatch(Objects::isNull)) {
                    LOG.warn("null child provided by " + provider);
                    result = result.stream().filter(Objects::nonNull).toList();
                }
            }
            catch (IndexNotReadyException exception) {
                throw new ProcessCanceledException(exception);
            }
            catch (ProcessCanceledException exception) {
                throw exception;
            }
            catch (Exception exception) {
                LOG.warn("unexpected error in " + provider, exception);
            }
        }
        result.forEach(node -> node.setParent(parent));
        return result;
    }

    @Override
    public void uiDataSnapshot(DataSink sink, Collection<? extends AbstractTreeNode> selection) {
        if (myProject.isDisposed() || selection.isEmpty()) {
            return;
        }
        for (TreeStructureProvider provider : EP_NAME.getExtensionList(myProject).reversed()) {
            try {
                provider.uiDataSnapshot(sink, selection);
            }
            catch (IndexNotReadyException | ProcessCanceledException ignore) {
            }
            catch (Exception exception) {
                LOG.warn("unexpected error in " + provider, exception);
            }
        }
    }
}
