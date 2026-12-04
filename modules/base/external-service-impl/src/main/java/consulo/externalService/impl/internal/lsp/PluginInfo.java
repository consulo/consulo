/*
 * Copyright 2013-2026 consulo.io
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
package consulo.externalService.impl.internal.lsp;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A plugin, installed or of the repository, as the client lists it.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public final class PluginInfo {
    public String id = "";
    public String name = "";
    public @Nullable String version;
    public @Nullable String vendor;
    /**
     * HTML
     */
    public @Nullable String description;
    /**
     * The name of {@link consulo.container.plugin.PluginDescriptorStatus}: why a plugin is not loaded when it is not OK
     */
    public String status = "";
    public boolean loaded;
    /**
     * Part of the platform, which can not be uninstalled
     */
    public boolean platform;
    public boolean experimental;
    /**
     * Installed, even when it is loaded only at the next start
     */
    public boolean installed;
    /**
     * Installed since the start, loaded at the next one
     */
    public boolean pendingInstall;
    /**
     * Uninstalled since the start, removed at the next one
     */
    public boolean pendingUninstall;
    /**
     * The version the plugin is updated to at the next start, or null when it is not updated
     */
    public @Nullable String pendingUpdateVersion;
    public int downloads;
    /**
     * The required dependencies, without the optional ones
     */
    public List<String> dependencies = new ArrayList<>();
    public List<String> optionalDependencies = new ArrayList<>();
    /**
     * The tags of the plugin - {@code template.plugin} marks a template, which only gathers the plugins of a kind of work
     */
    public List<String> tags = new ArrayList<>();
    /**
     * The icon in base64, an SVG, or null when the plugin has none
     */
    public @Nullable String iconLight;
    public @Nullable String iconDark;
}
