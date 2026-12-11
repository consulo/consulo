/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.versionControlSystem.change;

import com.google.common.primitives.Ints;
import consulo.component.util.text.UniqueNameGenerator;
import consulo.project.Project;
import consulo.util.collection.ContainerUtil;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

public class ChangeListUtil {

  /**
   * The first line of the message, with its runs of spaces collapsed, made unique among the change lists.
   */
  public static String createNameForChangeList(Project project, String commitMessage) {
    ChangeListManager changeListManager = ChangeListManager.getInstance(project);
    String message = commitMessage.trim();
    int lineEnd = message.indexOf('\n');
    String proposedName = (lineEnd >= 0 ? message.substring(0, lineEnd) : message).trim().replaceAll("[ ]{2,}", " ");
    return UniqueNameGenerator.generateUniqueName(proposedName, "", "", "-", "", name -> changeListManager.findChangeList(name) == null);
  }

  public static @Nullable LocalChangeList getPredefinedChangeList(String defaultName, ChangeListManager changeListManager) {
    LocalChangeList sameNamedList = changeListManager.findChangeList(defaultName);
    if (sameNamedList != null) return sameNamedList;
    return tryToMatchWithExistingChangelist(changeListManager, defaultName);
  }

  private static @Nullable LocalChangeList tryToMatchWithExistingChangelist(ChangeListManager changeListManager,
                                                                  String defaultName) {
    List<LocalChangeList> matched = ContainerUtil.findAll(changeListManager.getChangeListsCopy(),
                                                          list -> defaultName.contains(list.getName().trim()));

    return matched.isEmpty() ? null : Collections.max(matched,
                                                      (o1, o2) -> Ints.compare(o1.getName().trim().length(), o2.getName().trim().length()));
  }
}
