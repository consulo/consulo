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

import consulo.annotation.component.ExtensionImpl;
import consulo.fileEditor.FileEditorManager;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.ui.impl.internal.LspUIAccess;

import java.util.concurrent.CompletableFuture;

/**
 * {@code consulo/banners/close}: the client closed a file whose banners it showed, so its editor on the server goes too -
 * unless the client has it open as a document after all.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ExtensionImpl
public class LspBannersCloseHandler implements LspMethodHandler<BannersParams> {
    @Override
    public String getMethod() {
        return "consulo/banners/close";
    }

    @Override
    public Class<BannersParams> getParamsClass() {
        return BannersParams.class;
    }

    @Override
    public CompletableFuture<?> handle(LspRequestContext context, BannersParams params) {
        String uri = params.uri;
        LspBannerFile target = LspBannerFile.resolve(context, uri);
        if (uri == null || target == null || context.findDocument(uri) != null) {
            return CompletableFuture.completedFuture(null);
        }
        return LspUIAccess.INSTANCE.giveAsync(() -> {
            FileEditorManager.getInstance(target.project()).closeFile(target.file());
            return null;
        });
    }
}
