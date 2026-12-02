// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.ide.scratch;

import consulo.language.editor.impl.internal.scope.ScratchesNamedScope;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.ReadAction;
import consulo.application.dumb.DumbAware;
import consulo.application.progress.ProgressManager;
import consulo.application.util.ConcurrentFactoryMap;
import consulo.container.boot.ContainerPathManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.ide.projectView.impl.ProjectViewPaneImpl;
import consulo.ide.impl.idea.ide.projectView.impl.nodes.ProjectViewProjectNode;
import consulo.language.Language;
import consulo.language.editor.scratch.ScratchUtil;
import consulo.language.file.LanguageFileType;
import consulo.language.psi.*;
import consulo.language.psi.resolve.PsiElementProcessor;
import consulo.language.scratch.RootType;
import consulo.language.scratch.ScratchFileService;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ProjectType;
import consulo.project.ui.view.ProjectView;
import consulo.project.ui.view.ProjectViewPane;
import consulo.project.ui.view.tree.*;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.ex.tree.TreeHelper;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.JBIterable;
import consulo.util.io.FileUtil;
import consulo.util.lang.Comparing;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import consulo.virtualFileSystem.event.*;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentMap;

/**
 * @author gregsh
 */
@ExtensionImpl(id = "scratch", order = "last")
public class ScratchTreeStructureProvider implements TreeStructureProvider, DumbAware {
  private static final Logger LOG = Logger.getInstance(ScratchTreeStructureProvider.class);

  @Inject
  public ScratchTreeStructureProvider(Project project) {
    if (project.getType() == ProjectType.WELCOME) {
      project.getApplication().executeOnPooledThread(() -> createScratchRoot(ScratchRootType.getInstance()));
    }

    registerUpdaters(project, project, new Runnable() {
      ProjectViewPane updateTarget;

      @Override
      public void run() {
        if (updateTarget == null) {
          updateTarget = ProjectView.getInstance(project).getProjectViewPaneById(ProjectViewPaneImpl.ID);
        }
        if (updateTarget != null) updateTarget.updateFromRoot(true);
      }
    });
  }

  private static void registerUpdaters(Project project, Disposable disposable, Runnable onUpdate) {
    String scratchPath = FileUtil.toSystemIndependentName(FileUtil.toCanonicalPath(ContainerPathManager.get().getScratchPath()));
    VirtualFileManager.getInstance().addAsyncFileListener(events -> {
      boolean update = JBIterable.from(events).find(e -> {
        ProgressManager.checkCanceled();

        boolean isDirectory = isDirectory(e);
        VirtualFile parent = getNewParent(e);
        return parent != null && (ScratchUtil.isScratch(parent) || isDirectory && parent.getPath().startsWith(scratchPath));
      }) != null;

      return !update ? null : new AsyncFileListener.ChangeApplier() {
        @Override
        public void afterVfsChange() {
          onUpdate.run();
        }
      };
    }, disposable);
    ConcurrentMap<RootType, Disposable> disposables = ConcurrentFactoryMap.createMap(o -> Disposable.newDisposable(o.getDisplayName()));
    for (RootType rootType : RootType.getAllRootTypes()) {
      registerRootTypeUpdater(project, rootType, onUpdate, disposable, disposables);
    }
  }

  private static void registerRootTypeUpdater(
    Project project,
    RootType rootType,
    Runnable onUpdate,
    Disposable parentDisposable,
    Map<RootType, Disposable> disposables
  ) {
    if (rootType.isHidden()) return;
    Disposable rootDisposable = disposables.get(rootType);
    Disposer.register(parentDisposable, rootDisposable);
    ReadAction.nonBlocking(() -> rootType.registerTreeUpdater(project, parentDisposable, onUpdate))
      .expireWith(parentDisposable)
      .submitDefault();
  }

  private static VirtualFile getNewParent(VFileEvent e) {
    if (e instanceof VFileMoveEvent vfme) {
      return vfme.getNewParent();
    }
    else if (e instanceof VFileCopyEvent vfce) {
      return vfce.getNewParent();
    }
    else if (e instanceof VFileCreateEvent vfce) {
      return vfce.getParent();
    }
    else {
      return Objects.requireNonNull(e.getFile()).getParent();
    }
  }

  private static boolean isDirectory(VFileEvent e) {
    return switch (e) {
      case VFileCreateEvent ce -> ce.isDirectory();
      case VFileExistingFileEvent efe -> efe.getFile().isDirectory();
    };
  }

  @RequiredReadAction
  private static @Nullable PsiDirectory getDirectory(Project project, RootType rootType) {
    VirtualFile virtualFile = getVirtualFile(rootType);
    return virtualFile == null ? null : PsiManager.getInstance(project).findDirectory(virtualFile);
  }

  private static @Nullable VirtualFile getVirtualFile(RootType rootType) {
    String path = ScratchFileService.getInstance().getRootPath(rootType);
    return LocalFileSystem.getInstance().findFileByPath(path);
  }

  private static @Nullable AbstractTreeNode<?> createRootTypeNode(
    Project project,
    RootType rootType,
    ViewSettings settings
  ) {
    if (rootType.isHidden()) return null;
    MyRootNode node = new MyRootNode(project, rootType, settings);
    return node.isEmpty() ? null : node;
  }

  @Override
  public Collection<AbstractTreeNode> modify(
    AbstractTreeNode parent,
    Collection<AbstractTreeNode> children,
    ViewSettings settings
  ) {
    Project project = parent instanceof ProjectViewProjectNode ? parent.getProject() : null;
    if (project == null) return children;
    if (project.getApplication().isUnitTestMode()) return children;
    if (project.getType() == ProjectType.WELCOME) {
      return createWelcomeChildren(project, settings);
    }
    if (children.isEmpty()
        && JBIterable.from(RootType.getAllRootTypes()).filterMap(o -> createRootTypeNode(project, o, settings)).isEmpty()) {
      return children;
    }
    List<AbstractTreeNode> list = new ArrayList<>(children.size() + 1);
    list.addAll(children);
    list.add(new MyProjectNode(project, settings));
    return list;
  }

  private static void createScratchRoot(RootType rootType) {
    Path path = Path.of(ScratchFileService.getInstance().getRootPath(rootType));
    try {
      Files.createDirectories(path);
    }
    catch (IOException e) {
      LOG.error(e);
      return;
    }
    LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path);
  }

  @RequiredReadAction
  private static Collection<AbstractTreeNode> createWelcomeChildren(Project project, ViewSettings settings) {
    RootType rootType = ScratchRootType.getInstance();
    PsiDirectory directory = getDirectory(project, rootType);
    if (directory == null) {
      return List.of();
    }

    PsiFileSystemItemFilter filter = item -> !rootType.isIgnored(project, item.getVirtualFile());
    return List.of(new PsiDirectoryNode(project, directory, settings, filter) {
      @Override
      public Collection<AbstractTreeNode> getChildrenImpl() {
        return MyRootNode.getDirectoryChildrenImpl(getProject(), getValue(), getSettings(), getFilter());
      }

      @Override
      protected void updateImpl(PresentationData data) {
        super.updateImpl(data);
        data.setPresentableText(rootType.getDisplayName());
        data.setLocationString(LocalizeValue.empty());
      }
    });
  }

  private static final class MyProjectNode extends ProjectViewNode<String> {
    MyProjectNode(Project project, ViewSettings settings) {
      super(project, ScratchesNamedScope.ID, settings);
    }

    @Override
    public boolean contains(VirtualFile file) {
      return ScratchUtil.isScratch(file);
    }

    @RequiredReadAction
    @Override
    public Collection<? extends AbstractTreeNode<?>> getChildren() {
      List<AbstractTreeNode<?>> list = new ArrayList<>();
      Project project = Objects.requireNonNull(getProject());
      for (RootType rootType : RootType.getAllRootTypes()) {
        ContainerUtil.addIfNotNull(list, createRootTypeNode(project, rootType, getSettings()));
      }
      return list;
    }

    @Override
    protected void update(PresentationData presentation) {
      presentation.setPresentableText(getValue());
      presentation.setIcon(PlatformIconGroup.scopeScratches());
    }

    @Override
    public boolean canRepresent(Object element) {
      PsiElement item = element instanceof PsiElement psiElement ? psiElement : null;
      VirtualFile virtualFile = item == null ? null : PsiUtilCore.getVirtualFile(item);
      return virtualFile != null
        && Objects.equals(virtualFile.getPath(), FileUtil.toSystemIndependentName(ContainerPathManager.get().getScratchPath()));
    }
  }

  public static class MyRootNode extends ProjectViewNode<RootType> implements PsiFileSystemItemFilter {
    MyRootNode(Project project, RootType type, ViewSettings settings) {
      super(project, type, settings);
    }

    public RootType getRootType() {
      return Objects.requireNonNull(getValue());
    }

    @Override
    public boolean contains(VirtualFile file) {
      return getValue().containsFile(file);
    }

    @Override
    public @Nullable VirtualFile getVirtualFile() {
      return ScratchTreeStructureProvider.getVirtualFile(getRootType());
    }

    @Override
    public Collection<VirtualFile> getRoots() {
      return getDefaultRootsFor(getVirtualFile());
    }

    @RequiredReadAction
    @Override
    public Collection<? extends AbstractTreeNode> getChildren() {
      //noinspection ConstantConditions
      return getDirectoryChildrenImpl(getProject(), getDirectory(), getSettings(), this);
    }

    PsiDirectory getDirectory() {
      //noinspection ConstantConditions
      return ScratchTreeStructureProvider.getDirectory(getProject(), getValue());
    }

    @Override
    protected void update(PresentationData presentation) {
      presentation.setIcon(PlatformIconGroup.nodesFolder());
      presentation.setPresentableText(getRootType().getDisplayName());
    }

    @Override
    public boolean canRepresent(Object element) {
      return Comparing.equal(getDirectory(), element);
    }

    public boolean isEmpty() {
      VirtualFile root = getVirtualFile();
      if (root == null) return true;
      RootType rootType = getRootType();
      Project project = Objects.requireNonNull(getProject());
      for (VirtualFile f : root.getRequiredChildren()) {
        if (!rootType.isIgnored(project, f)) return false;
      }
      return true;
    }

    @Override
    public boolean shouldShow(PsiFileSystemItem item) {
      //noinspection ConstantConditions
      return !getRootType().isIgnored(getProject(), item.getVirtualFile());
    }

    static Collection<AbstractTreeNode> getDirectoryChildrenImpl(
      Project project,
      @Nullable PsiDirectory directory,
      ViewSettings settings,
      PsiFileSystemItemFilter filter
    ) {
      List<AbstractTreeNode> result = new ArrayList<>();
      PsiElementProcessor<PsiFileSystemItem> processor = element -> {
        if (!filter.shouldShow(element)) {
          // skip
        }
        else if (element instanceof PsiDirectory psiDirectory) {
          result.add(new PsiDirectoryNode(project, psiDirectory, settings, filter) {
            @Override
            public Collection<AbstractTreeNode> getChildrenImpl() {
              //noinspection ConstantConditions
              return getDirectoryChildrenImpl(getProject(), getValue(), getSettings(), getFilter());
            }
          });
        }
        else if (element instanceof PsiFile file) {
          result.add(new PsiFileNode(project, file, settings) {
            @Override
            public Comparable<ExtensionSortKey> getTypeSortKey() {
              PsiFile value = getValue();
              Language language = value == null ? null : value.getLanguage();
              LanguageFileType fileType = language == null ? null : language.getAssociatedFileType();
              return fileType == null ? null : new ExtensionSortKey(fileType.getDefaultExtension());
            }
          });
        }
        return true;
      };

      return TreeHelper.calculateYieldingToWriteAction(() -> {
        if (directory == null || !directory.isValid()) return Collections.emptyList();
        directory.processChildren(processor);
        return result;
      });
    }
  }
}
