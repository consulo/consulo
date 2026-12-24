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

package consulo.language.editor.refactoring.event;

import consulo.language.psi.PsiElement;
import consulo.logging.Logger;
import consulo.util.collection.Lists;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class RefactoringElementListenerComposite implements RefactoringElementListener, UndoRefactoringElementListener {
  private static final Logger LOG = Logger.getInstance(RefactoringElementListenerComposite.class);

  /**
   * Asks every candidate that is a {@link RefactoringListenerProvider} for its listener of the element; the other candidates
   * are passed over, and so is a provider that fails, after its error is logged.
   *
   * @param candidates objects that may provide a listener, the run configurations of a project for example
   * @return the listeners of the providers as one listener, or null when none of them has a listener for the element
   */
  public static @Nullable RefactoringElementListener fromProviders(Iterable<?> candidates, PsiElement element) {
    RefactoringElementListenerComposite composite = null;
    for (Object candidate : candidates) {
      if (candidate instanceof RefactoringListenerProvider provider) {
        RefactoringElementListener listener;
        try {
          listener = provider.getRefactoringElementListener(element);
        }
        catch (Exception e) {
          LOG.error(e);
          continue;
        }
        if (listener != null) {
          if (composite == null) {
            composite = new RefactoringElementListenerComposite();
          }
          composite.addListener(listener);
        }
      }
    }
    return composite;
  }

  private final List<RefactoringElementListener> myListeners = Lists.newLockFreeCopyOnWriteList();

  public void addListener(RefactoringElementListener listener){
    myListeners.add(listener);
  }

  @Override
  public void elementMoved(PsiElement newElement){
    for (RefactoringElementListener myListener : myListeners) {
      myListener.elementMoved(newElement);
    }
  }

  @Override
  public void elementRenamed(PsiElement newElement){
    for (RefactoringElementListener myListener : myListeners) {
      myListener.elementRenamed(newElement);
    }
  }

  @Override
  public void undoElementMovedOrRenamed(PsiElement newElement, String oldQualifiedName) {
    for (RefactoringElementListener listener : myListeners) {
      if (listener instanceof UndoRefactoringElementListener) {
        ((UndoRefactoringElementListener)listener).undoElementMovedOrRenamed(newElement, oldQualifiedName);
      }
    }
  }
}
