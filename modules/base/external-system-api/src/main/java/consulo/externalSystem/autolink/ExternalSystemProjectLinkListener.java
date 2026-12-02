// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.externalSystem.autolink;

/**
 * Instance of this interface should be notified by external system plugin code when related project is (un)linked
 *
 * @see ExternalSystemUnlinkedProjectAware for details
 */
public interface ExternalSystemProjectLinkListener {
    default void onProjectLinked(String externalProjectPath) {
    }

    default void onProjectUnlinked(String externalProjectPath) {
    }
}
