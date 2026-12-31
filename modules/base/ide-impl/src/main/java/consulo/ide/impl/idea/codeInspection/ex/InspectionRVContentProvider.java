/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInspection.ex;

import consulo.annotation.access.RequiredReadAction;
import consulo.ide.impl.idea.codeInspection.ui.*;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.internal.intention.ActionClassHolder;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.Objects;
import java.util.function.Function;

/**
 * @author anna
 * @since 2007-01-10
 */
public abstract class InspectionRVContentProvider {
  private static final Logger LOG = Logger.getInstance(InspectionRVContentProvider.class);
  private final Project myProject;

  public InspectionRVContentProvider(Project project) {
    myProject = project;
  }

  protected interface UserObjectContainer<T> {
    @Nullable UserObjectContainer<T> getOwner();

    
    RefElementNode createNode(InspectionToolPresentation presentation);

    
    T getUserObject();

    @Nullable String getModule();

    boolean areEqual(T o1, T o2);

    boolean supportStructure();
  }

  public abstract boolean checkReportedProblems(GlobalInspectionContextImpl context, InspectionToolWrapper toolWrapper);

  /**
   * @return the fixes which every selected problem has
   */
  @RequiredReadAction
  public QuickFixAction[] getQuickFixes(InspectionToolWrapper toolWrapper, InspectionTree tree) {
    InspectionToolPresentation presentation = tree.getContext().getPresentation(toolWrapper);
    CommonProblemDescriptor[] descriptors = tree.getSelectedDescriptors();
    if (descriptors.length > 0) {
      return getCommonFixes(toolWrapper, descriptors);
    }
    // the tool found the elements and not places in them
    RefEntity[] refEntities = tree.getSelectedElements();
    QuickFixAction[] fixes = refEntities.length == 0 ? null : presentation.getQuickFixes(refEntities);
    return fixes == null ? new QuickFixAction[0] : Arrays.stream(fixes).filter(Objects::nonNull).toArray(QuickFixAction[]::new);
  }

  private static QuickFixAction[] getCommonFixes(InspectionToolWrapper toolWrapper, CommonProblemDescriptor[] descriptors) {
    Map<Class<?>, LocalQuickFixWrapper> result = null;
    for (CommonProblemDescriptor descriptor : descriptors) {
      QuickFix[] fixes = descriptor.getFixes();
      if (fixes == null || fixes.length == 0) {
        continue;
      }
      Map<Class<?>, QuickFix> fixesByClass = new LinkedHashMap<>();
      for (QuickFix fix : fixes) {
        if (fix != null) {
          fixesByClass.putIfAbsent(getFixClass(fix), fix);
        }
      }
      // the fixes of the first problem, and then only the ones which the others have too
      if (result == null) {
        result = new LinkedHashMap<>();
        for (Map.Entry<Class<?>, QuickFix> entry : fixesByClass.entrySet()) {
          result.put(entry.getKey(), new LocalQuickFixWrapper(entry.getValue(), toolWrapper));
        }
      }
      else {
        result.keySet().retainAll(fixesByClass.keySet());
        result.forEach((fixClass, wrapper) -> {
          if (!wrapper.getFix().getName().equals(fixesByClass.get(fixClass).getName())) {
            wrapper.setText(InspectionLocalize.inspectionDescriptorProviderApplyFix(""));
          }
        });
      }
    }
    return result == null ? new QuickFixAction[0] : result.values().toArray(new QuickFixAction[0]);
  }

  /**
   * @return the fixes which only some of the selected problems have, the most common ones go first
   */
  @RequiredReadAction
  public List<QuickFixAction> getPartialQuickFixes(InspectionToolWrapper toolWrapper, InspectionTree tree) {
    CommonProblemDescriptor[] descriptors = tree.getSelectedDescriptors();
    Map<Class<?>, QuickFix> fixes = new LinkedHashMap<>();
    Map<Class<?>, Integer> occurrences = new HashMap<>();
    for (CommonProblemDescriptor descriptor : descriptors) {
      QuickFix[] descriptorFixes = descriptor.getFixes();
      if (descriptorFixes == null) {
        continue;
      }
      Set<Class<?>> classes = new HashSet<>();
      for (QuickFix fix : descriptorFixes) {
        if (fix != null && classes.add(getFixClass(fix))) {
          fixes.putIfAbsent(getFixClass(fix), fix);
          occurrences.merge(getFixClass(fix), 1, Integer::sum);
        }
      }
    }

    List<QuickFixAction> result = new ArrayList<>();
    fixes.keySet().stream()
      .filter(fixClass -> occurrences.get(fixClass) != descriptors.length)
      .sorted(Comparator.comparing((Class<?> fixClass) -> occurrences.get(fixClass)).reversed())
      .forEach(fixClass -> {
        QuickFix fix = fixes.get(fixClass);
        LocalQuickFixWrapper wrapper = new LocalQuickFixWrapper(fix, toolWrapper);
        wrapper.setText(InspectionLocalize.inspectionsViewFixNProblems(fix.getName(), occurrences.get(fixClass)));
        result.add(wrapper);
      });
    return result;
  }

  private static Class<?> getFixClass(QuickFix fix) {
    return fix instanceof ActionClassHolder holder ? holder.getActionClass() : fix.getClass();
  }

  public void appendToolNodeContent(GlobalInspectionContextImpl context,
                                    InspectionNode toolNode,
                                    InspectionTreeNode parentNode,
                                    boolean showStructure) {
    InspectionToolWrapper wrapper = toolNode.getToolWrapper();
    InspectionToolPresentation presentation = context.getPresentation(wrapper);
    Map<String, Set<RefEntity>> content = presentation.getContent();
    Map<RefEntity, CommonProblemDescriptor[]> problems = presentation.getProblemElements();
    Map<String, Set<RefEntity>> contents = content == null ? new HashMap<String, Set<RefEntity>>() : content;
    appendToolNodeContent(context, toolNode, parentNode, showStructure, contents, problems);
  }

  public abstract void appendToolNodeContent(GlobalInspectionContextImpl context,
                                             InspectionNode toolNode,
                                             InspectionTreeNode parentNode,
                                             boolean showStructure,
                                             Map<String, Set<RefEntity>> contents,
                                             Map<RefEntity, CommonProblemDescriptor[]> problems);

  protected abstract void appendDescriptor(GlobalInspectionContextImpl context,
                                           InspectionToolWrapper toolWrapper,
                                           UserObjectContainer container,
                                           InspectionPackageNode pNode,
                                           boolean canPackageRepeat);

  public boolean isContentLoaded() {
    return true;
  }

  protected <T> List<InspectionTreeNode> buildTree(GlobalInspectionContextImpl context,
                                                   Map<String, Set<T>> packageContents,
                                                   boolean canPackageRepeat,
                                                   InspectionToolWrapper toolWrapper,
                                                   Function<T, UserObjectContainer<T>> computeContainer,
                                                   boolean showStructure) {
    List<InspectionTreeNode> content = new ArrayList<InspectionTreeNode>();
    Map<String, Map<String, InspectionPackageNode>> module2PackageMap = new HashMap<String, Map<String, InspectionPackageNode>>();
    boolean supportStructure = showStructure;
    for (String packageName : packageContents.keySet()) {
      Set<T> elements = packageContents.get(packageName);
      for (T userObject : elements) {
        UserObjectContainer<T> container = computeContainer.apply(userObject);
        supportStructure &= container.supportStructure();
        String moduleName = showStructure ? container.getModule() : null;
        Map<String, InspectionPackageNode> packageNodes = module2PackageMap.get(moduleName);
        if (packageNodes == null) {
          packageNodes = new HashMap<String, InspectionPackageNode>();
          module2PackageMap.put(moduleName, packageNodes);
        }
        InspectionPackageNode pNode = packageNodes.get(packageName);
        if (pNode == null) {
          pNode = new InspectionPackageNode(packageName);
          packageNodes.put(packageName, pNode);
        }
        appendDescriptor(context, toolWrapper, container, pNode, canPackageRepeat);
      }
    }
    if (supportStructure) {
      Map<String, InspectionModuleNode> moduleNodes = new HashMap<>();
      for (String moduleName : module2PackageMap.keySet()) {
        Map<String, InspectionPackageNode> packageNodes = module2PackageMap.get(moduleName);
        for (InspectionPackageNode packageNode : packageNodes.values()) {
          if (packageNode.getChildCount() > 0) {
            InspectionModuleNode moduleNode = moduleNodes.get(moduleName);
            if (moduleNode == null) {
              if (moduleName != null) {
                Module module = ModuleManager.getInstance(myProject).findModuleByName(moduleName);
                if (module != null) {
                  moduleNode = new InspectionModuleNode(module);
                  moduleNodes.put(moduleName, moduleNode);
                }
                else { //module content was removed ?
                  continue;
                }
              } else {
                content.addAll(packageNodes.values());
                break;
              }
            }
            if (packageNode.getPackageName() != null) {
              moduleNode.add(packageNode);
            } else {
              for(int i = packageNode.getChildCount() - 1; i >= 0; i--) {
                moduleNode.add(packageNode.getChildAt(i));
              }
            }
          }
        }
      }
      content.addAll(moduleNodes.values());
    }
    else {
      for (Map<String, InspectionPackageNode> packageNodes : module2PackageMap.values()) {
        for (InspectionPackageNode pNode : packageNodes.values()) {
          for (int i = 0; i < pNode.getChildCount(); i++) {
            InspectionTreeNode childNode = pNode.getChildAt(i);
            if (childNode instanceof ProblemDescriptionNode) {
              content.add(pNode);
              break;
            }
            LOG.assertTrue(childNode instanceof RefElementNode, childNode.getClass().getName());
            RefElementNode elementNode = (RefElementNode)childNode;
            Set<RefElementNode> parentNodes = new LinkedHashSet<RefElementNode>();
            if (pNode.getPackageName() != null) {
              parentNodes.add(elementNode);
            } else {
              boolean hasElementNodeUnder = true;
              for(int e = 0; e < elementNode.getChildCount(); e++) {
                InspectionTreeNode grandChildNode = elementNode.getChildAt(e);
                if (grandChildNode instanceof ProblemDescriptionNode) {
                  hasElementNodeUnder = false;
                  break;
                }
                LOG.assertTrue(grandChildNode instanceof RefElementNode);
                parentNodes.add((RefElementNode)grandChildNode);
              }
              if (!hasElementNodeUnder) {
                content.add(elementNode);
                continue;
              }
            }
            for (RefElementNode parentNode : parentNodes) {
              final List<ProblemDescriptionNode> nodes = new ArrayList<ProblemDescriptionNode>();
              parentNode.traverse(node -> {
                if (node instanceof ProblemDescriptionNode descriptionNode) {
                  nodes.add(descriptionNode);
                }
              });
              if (nodes.isEmpty()) continue;  //FilteringInspectionTool == DeadCode
              parentNode.removeAllChildren();
              for (ProblemDescriptionNode node : nodes) {
                parentNode.add(node);
              }
            }
            content.addAll(parentNodes);
          }
        }
      }
    }
    return content;
  }

  
  protected static RefElementNode addNodeToParent(UserObjectContainer container,
                                                  InspectionToolPresentation presentation,
                                                  InspectionTreeNode parentNode) {
    RefElementNode nodeToBeAdded = container.createNode(presentation);
    RefElementNode prevNode = null;
    while (true) {
      RefElementNode currentNode = prevNode == null ? nodeToBeAdded : container.createNode(presentation);
      RefElementNode sameNode = findNode(parentNode, container);
      if (sameNode != null) {
        if (prevNode == null) {
          return sameNode;
        }
        sameNode.add(prevNode);
        return nodeToBeAdded;
      }

      if (prevNode != null) {
        currentNode.add(prevNode);
      }
      UserObjectContainer owner = container.getOwner();
      if (owner == null) {
        parentNode.add(currentNode);
        return nodeToBeAdded;
      }
      container = owner;
      prevNode = currentNode;
    }
  }

  @SuppressWarnings("unchecked")
  private static @Nullable RefElementNode findNode(InspectionTreeNode node, UserObjectContainer container) {
    for (InspectionTreeNode child : node.getChildren()) {
      RefElementNode found = findNode(child, container);
      if (found != null) {
        return found;
      }
    }
    return node instanceof RefElementNode elementNode && container.areEqual(elementNode.getUserObject(), container.getUserObject())
      ? elementNode
      : null;
  }

  protected static void merge(InspectionTreeNode child, InspectionTreeNode parent, boolean merge) {
    if (merge) {
      for (InspectionTreeNode current : parent.getChildren()) {
        if (child.getClass() == current.getClass() && isSame(child, current)) {
          for (InspectionTreeNode node : List.copyOf(child.getChildren())) {
            merge(node, current, true);
          }
          return;
        }
      }
    }
    parent.add(child);
  }

  private static boolean isSame(InspectionTreeNode child, InspectionTreeNode current) {
    if (current instanceof InspectionPackageNode currentPackage && child instanceof InspectionPackageNode childPackage) {
      return Objects.equals(currentPackage.getPackageName(), childPackage.getPackageName());
    }
    if (current instanceof RefElementNode currentElement && child instanceof RefElementNode childElement) {
      RefEntity entity1 = currentElement.getElement();
      RefEntity entity2 = childElement.getElement();
      return entity1 != null && entity2 != null && entity1.getName().equals(entity2.getName());
    }
    if (current instanceof InspectionNode currentTool && child instanceof InspectionNode childTool) {
      return currentTool.getToolWrapper().getShortName().equals(childTool.getToolWrapper().getShortName());
    }
    return current instanceof InspectionModuleNode currentModule
      && child instanceof InspectionModuleNode childModule
      && currentModule.getName().equals(childModule.getName());
  }
}
