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
package consulo.versionControlSystem.update;

import consulo.configurable.UnnamedConfigurable;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.VcsConfiguration;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.ui.UpdateOrStatusOptionsDialogDescriptor;

import java.util.SequencedMap;

public interface ActionInfo {
    ActionInfo UPDATE = new ActionInfo() {
        @Override
        public boolean showOptions(Project project) {
            return ProjectLevelVcsManager.getInstance(project).getOptions(VcsConfiguration.StandardOption.UPDATE).getValue();
        }

        @Override
        public UpdateEnvironment getEnvironment(AbstractVcs vcs) {
            return vcs.getUpdateEnvironment();
        }

        @Override
        public String getActionName() {
            return VcsLocalize.actionNameUpdate().get();
        }

        @Override
        @RequiredUIAccess
        public DialogDescriptor createOptionsDialog(
            Project project,
            SequencedMap<UnnamedConfigurable, AbstractVcs> envToConfMap,
            String scopeName
        ) {
            return new UpdateOrStatusOptionsDialogDescriptor(
                VcsLocalize.actionDisplayNameUpdateScope(scopeName),
                "update",
                envToConfMap,
                ProjectLevelVcsManager.getInstance(project).getOptions(VcsConfiguration.StandardOption.UPDATE)
            );
        }

        @Override
        public String getActionName(String scopeName) {
            return VcsLocalize.actionNameUpdateScope(scopeName).get();
        }

        @Override
        public String getGroupName(FileGroup fileGroup) {
            return fileGroup.getUpdateName();
        }

        @Override
        public boolean canGroupByChangelist() {
            return true;
        }

        @Override
        public boolean canChangeFileStatus() {
            return false;
        }
    };

    ActionInfo STATUS = new ActionInfo() {
        @Override
        public boolean showOptions(Project project) {
            return ProjectLevelVcsManager.getInstance(project).getOptions(VcsConfiguration.StandardOption.STATUS).getValue();
        }

        @Override
        public UpdateEnvironment getEnvironment(AbstractVcs vcs) {
            return vcs.getStatusEnvironment();
        }

        @Override
        @RequiredUIAccess
        public DialogDescriptor createOptionsDialog(
            Project project,
            SequencedMap<UnnamedConfigurable, AbstractVcs> envToConfMap,
            String scopeName
        ) {
            return new UpdateOrStatusOptionsDialogDescriptor(
                VcsLocalize.actionDisplayNameCheckScopeStatus(scopeName),
                "status",
                envToConfMap,
                ProjectLevelVcsManager.getInstance(project).getOptions(VcsConfiguration.StandardOption.STATUS)
            );
        }

        @Override
        public String getActionName() {
            return VcsLocalize.actionNameCheckStatus().get();
        }

        @Override
        public String getActionName(String scopeName) {
            return VcsLocalize.actionNameCheckScopeStatus(scopeName).get();
        }

        @Override
        public String getGroupName(FileGroup fileGroup) {
            return fileGroup.getStatusName();
        }

        @Override
        public boolean canGroupByChangelist() {
            return false;
        }

        @Override
        public boolean canChangeFileStatus() {
            return true;
        }
    };

    ActionInfo INTEGRATE = new ActionInfo() {
        @Override
        public boolean showOptions(Project project) {
            return true;
        }

        @Override
        public UpdateEnvironment getEnvironment(AbstractVcs vcs) {
            return vcs.getIntegrateEnvironment();
        }

        @Override
        @RequiredUIAccess
        public DialogDescriptor createOptionsDialog(
            Project project,
            SequencedMap<UnnamedConfigurable, AbstractVcs> envToConfMap,
            String scopeName
        ) {
            return new UpdateOrStatusOptionsDialogDescriptor(
                VcsLocalize.actionDisplayNameIntegrateScope(scopeName),
                "integrate",
                envToConfMap,
                null
            );
        }

        @Override
        public boolean canChangeFileStatus() {
            return true;
        }

        @Override
        public String getActionName(String scopeName) {
            return VcsLocalize.actionNameIntegrateScope(scopeName).get();
        }

        @Override
        public String getActionName() {
            return VcsLocalize.actionNameIntegrate().get();
        }

        @Override
        public String getGroupName(FileGroup fileGroup) {
            return fileGroup.getUpdateName();
        }

        @Override
        public boolean canGroupByChangelist() {
            return false;
        }
    };

    boolean showOptions(Project project);

    UpdateEnvironment getEnvironment(AbstractVcs vcs);

    @RequiredUIAccess
    DialogDescriptor createOptionsDialog(
        Project project,
        SequencedMap<UnnamedConfigurable, AbstractVcs> envToConfMap,
        String scopeName
    );

    String getActionName(String scopeName);

    String getActionName();

    String getGroupName(FileGroup fileGroup);

    boolean canGroupByChangelist();

    boolean canChangeFileStatus();
}
