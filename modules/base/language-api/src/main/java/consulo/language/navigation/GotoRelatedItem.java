/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.language.navigation;

import consulo.navigation.NavigationRunner;
import consulo.language.psi.util.PsiNavigateUtil;
import consulo.language.psi.PsiElement;
import consulo.ui.image.Image;

import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * @author Dmitry Avdeev
 * @author Konstantin Bulenkov
 */
public class GotoRelatedItem {
  private final String myGroup;
  private final int myMnemonic;
  private final @Nullable PsiElement myElement;
  public static final String DEFAULT_GROUP_NAME = "";

  protected GotoRelatedItem(@Nullable PsiElement element, String group, int mnemonic) {
    myElement = element;
    myGroup = group;
    myMnemonic = mnemonic;
  }

  public GotoRelatedItem(PsiElement element, String group) {
    this(element, group, -1);
  }

  public GotoRelatedItem(PsiElement element) {
    this(element, DEFAULT_GROUP_NAME);
  }

  public void navigate() {
    PsiNavigateUtil.navigate(myElement);
  }

  public @Nullable String getCustomName() {
    return null;
  }

  public @Nullable String getCustomContainerName() {
    return null;
  }

  public @Nullable Image getCustomIcon() {
    return null;
  }

  public @Nullable PsiElement getElement() {
    return myElement;
  }

  public int getMnemonic() {
    return myMnemonic;
  }
  public static List<GotoRelatedItem> createItems(Collection<? extends PsiElement> elements) {
    return createItems(elements, DEFAULT_GROUP_NAME);
  }

  public static List<GotoRelatedItem> createItems(Collection<? extends PsiElement> elements, String group) {
    List<GotoRelatedItem> items = new ArrayList<>(elements.size());
    for (PsiElement element : elements) {
      items.add(new GotoRelatedItem(element, group));
    }
    return items;
  }

  @Override
  public boolean equals(@Nullable Object o) {
    if (this == o) return true;
    if (o == null || getClass() != o.getClass()) return false;

    GotoRelatedItem that = (GotoRelatedItem)o;

    return Objects.equals(myElement, that.myElement);
  }

  public String getGroup() {
    return myGroup;
  }

  @Override
  public int hashCode() {
    return myElement != null ? myElement.hashCode() : 0;
  }
}
