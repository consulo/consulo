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

import consulo.ide.impl.idea.codeInspection.ui.*;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.project.Project;

import org.jspecify.annotations.Nullable;
import java.util.*;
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

  public abstract @Nullable QuickFixAction[] getQuickFixes(InspectionToolWrapper toolWrapper, InspectionTree tree);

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
