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
package consulo.lsp.ide.impl.internal.startup;

import consulo.container.boot.ContainerPathManager;

import org.jspecify.annotations.Nullable;

import java.io.File;

/**
 * The paths are chosen by the client which starts the server: each is read from a system property, under the same names
 * the desktop manager answers to, or else from an environment variable, which is what most editors can set for a language
 * server. There is no default for the home, config and system paths: a server started without them stops, instead of
 * writing into its installation or the home of the user.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
class LspContainerPathManager extends ContainerPathManager {
    private static final PathOption HOME_PATH = new PathOption("CONSULO_HOME_PATH", "consulo.home.path", "idea.home.path");
    private static final PathOption CONFIG_PATH = new PathOption("CONSULO_CONFIG_PATH", "consulo.config.path", "idea.config.path");
    private static final PathOption SYSTEM_PATH = new PathOption("CONSULO_SYSTEM_PATH", "consulo.system.path", "idea.system.path");
    private static final PathOption SCRATCH_PATH = new PathOption("CONSULO_SCRATCH_PATH", "consulo.scratch.path", "idea.scratch.path");
    private static final PathOption LOG_PATH = new PathOption("CONSULO_LOG_PATH", "consulo.log.path", "idea.log.path");
    private static final PathOption PLUGINS_PATHS = new PathOption("CONSULO_PLUGINS_PATHS", "consulo.plugins.paths");
    private static final PathOption INSTALL_PLUGINS_PATH = new PathOption("CONSULO_INSTALL_PLUGINS_PATH", "consulo.install.plugins.path");

    @Override
    public String getHomePath() {
        return HOME_PATH.require();
    }

    /**
     * The server has no launcher directory of its own - the client starts it - so the helper processes it runs, such as
     * the Maven server, work in its home.
     */
    @Override
    public String getBinPath() {
        return getHomePath();
    }

    @Override
    public File getAppHomeDirectory() {
        return new File(System.getProperty("user.dir"));
    }

    @Override
    public String getConfigPath() {
        return getAbsolutePath(CONFIG_PATH.require());
    }

    @Override
    public String getSystemPath() {
        return getAbsolutePath(SYSTEM_PATH.require());
    }

    @Override
    public String getScratchPath() {
        String value = SCRATCH_PATH.select();
        return value != null ? getAbsolutePath(value) : super.getScratchPath();
    }

    @Override
    public File getLogPath() {
        String value = LOG_PATH.select();
        return value != null ? new File(getAbsolutePath(value)) : super.getLogPath();
    }

    @Override
    public File getDocumentsDir() {
        return new File(System.getProperty("user.dir"), "Consulo Projects");
    }

    @Override
    public String getInstallPluginsPath() {
        String value = INSTALL_PLUGINS_PATH.select();
        return value != null ? getAbsolutePath(value) : super.getInstallPluginsPath();
    }

    @Override
    public String[] getPluginsPaths() {
        String value = PLUGINS_PATHS.select();
        if (value == null) {
            return super.getPluginsPaths();
        }

        String[] paths = value.split(File.pathSeparator);
        for (int i = 0; i < paths.length; i++) {
            paths[i] = getAbsolutePath(paths[i]);
        }
        return paths;
    }

    private static String getAbsolutePath(String path) {
        String value = trimPathQuotes(path);
        if (value.startsWith("~/") || value.startsWith("~\\")) {
            value = System.getProperty("user.home") + value.substring(1);
        }
        return new File(value).getAbsolutePath();
    }

    private static String trimPathQuotes(String path) {
        if (path.length() >= 3 && path.charAt(0) == '"' && path.charAt(path.length() - 1) == '"') {
            return path.substring(1, path.length() - 1);
        }
        return path;
    }

    /**
     * A path the client sets, by one of the system properties or else by the environment variable.
     */
    private record PathOption(String environmentVariable, String... properties) {
        @Nullable String select() {
            for (String property : properties) {
                String value = System.getProperty(property);
                if (value != null && !value.isEmpty()) {
                    return value;
                }
            }

            String value = System.getenv(environmentVariable);
            return value != null && !value.isEmpty() ? value : null;
        }

        String require() {
            String value = select();
            if (value == null) {
                throw new IllegalStateException(
                    "The path is not set: pass the system property -D" + properties[0] +
                        " or the environment variable " + environmentVariable
                );
            }
            return value;
        }
    }
}
