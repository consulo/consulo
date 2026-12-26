/*
 * Copyright 2013-2019 consulo.io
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
package consulo.sandboxPlugin.ide.remoteServer;

import consulo.annotation.component.ExtensionImpl;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.execution.configuration.fragment.RunConfigurationFragmentEditor;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.remoteServer.RemoteServerConfigurable;
import consulo.remoteServer.ServerType;
import consulo.remoteServer.configuration.RemoteServer;
import consulo.remoteServer.configuration.deployment.*;
import consulo.remoteServer.runtime.ServerConnector;
import consulo.remoteServer.runtime.ServerTaskExecutor;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * @author VISTALL
 * @since 2019-02-25
 */
@ExtensionImpl
public class SandServerType extends ServerType<SandServerConfiguration> {
    public SandServerType() {
        super("sand", "SandDeployment", LocalizeValue.localizeTODO("Sand"), PlatformIconGroup.actionsHelp());
    }

    
    @Override
    public SandServerConfiguration createDefaultConfiguration() {
        return new SandServerConfiguration();
    }

    @Override
    
    public RemoteServerConfigurable createServerConfigurable(SandServerConfiguration configuration) {
        return new RemoteServerConfigurable() {
            @RequiredUIAccess
            @Override
            public boolean isModified() {
                return false;
            }

            @RequiredUIAccess
            @Override
            public void fillForm(FormBuilder form, Disposable parentDisposable) {
                form.addBottom(Label.create(LocalizeValue.localizeTODO("Sand stub UI")));
            }

            @RequiredUIAccess
            @Override
            public void apply() throws ConfigurationException {

            }

            @RequiredUIAccess
            @Override
            public void reset() {

            }
        };
    }

    @Override
    public DeploymentConfigurator<?, SandServerConfiguration> createDeploymentConfigurator(Project project) {
        return new DeploymentConfigurator<>() {
            
            @Override
            public List<DeploymentSource> getAvailableDeploymentSources() {
                Module[] modules = ModuleManager.getInstance(project).getModules();
                DeploymentSourceFactory deploymentSourceFactory = project.getInstance(DeploymentSourceFactory.class);
                return Arrays.stream(modules)
                    .map(module -> deploymentSourceFactory.createModuleDeploymentSource(module))
                    .collect(Collectors.toList());
            }

            
            @Override
            public DeploymentConfiguration createDefaultConfiguration(DeploymentSource source) {
                return new DummyDeploymentConfiguration();
            }

            @Override
            public @Nullable RunConfigurationFragmentEditor<DeploymentConfiguration> createEditor(DeploymentSource source, @Nullable RemoteServer<SandServerConfiguration> server) {
                return null;
            }
        };
    }

    
    @Override
    public ServerConnector<?> createConnector(SandServerConfiguration configuration, ServerTaskExecutor asyncTasksExecutor) {
        return new ServerConnector<>() {
            @Override
            public void connect(ConnectionCallback<DeploymentConfiguration> callback) {
                callback.errorOccurred(LocalizeValue.localizeTODO("error"));
            }
        };
    }
}
