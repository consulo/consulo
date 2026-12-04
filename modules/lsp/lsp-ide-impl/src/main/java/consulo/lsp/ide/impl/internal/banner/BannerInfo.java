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
package consulo.lsp.ide.impl.internal.banner;

import java.util.ArrayList;
import java.util.List;

/**
 * A banner of an editor as the client shows it: a notification with the actions as its buttons.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public class BannerInfo {
    public String provider = "";
    /**
     * info, success, warning or error
     */
    public String kind = "info";
    public String text = "";
    public List<String> actions = new ArrayList<>();
}
