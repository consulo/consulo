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
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.fileEditor.FileEditorManager;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.ui.impl.internal.LspUIAccess;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.util.TextWithMnemonic;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.lang.StringUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * {@code consulo/banners}: the banners of the editor of a file, which the client shows as notifications. A file the client
 * shows without the server - one of a language the server does not support, which the banners are about most - is
 * opened in an editor of the server for them, until {@code consulo/banners/close}.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ExtensionImpl
public class LspBannersHandler implements LspMethodHandler<BannersParams> {
    private static final Object NO_INPUT = new Object();

    @Override
    public String getMethod() {
        return "consulo/banners";
    }

    @Override
    public Class<BannersParams> getParamsClass() {
        return BannersParams.class;
    }

    @Override
    public CompletableFuture<List<BannerInfo>> handle(LspRequestContext context, BannersParams params) {
        String uri = params.uri;
        LspBannerFile target = LspBannerFile.resolve(context, uri);
        if (uri == null || target == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        CoroutineScope scope = CoroutineScope.of(target.project().coroutineContext());
        scope.putCopyableUserData(UIAccess.KEY, LspUIAccess.INSTANCE);
        return Coroutine
            .first(UIAction.<Object, Object>await(ignored -> {
                FileEditorManager manager = FileEditorManager.getInstance(target.project());
                if (manager.getSelectedEditor(target.file()) == null) {
                    // the banners are collected from the editor, so it has to be there
                    return manager.openFileAsync(target.file(), false).thenApply(result -> ignored);
                }
                return CompletableFuture.completedFuture(ignored);
            }))
            .then(ReadLock.<Object, List<BannerInfo>>apply(ignored -> {
                List<BannerInfo> banners = new ArrayList<>();
                LspBanners.collect(target.project(), target.file(), (providerId, banner) -> banners.add(info(providerId, banner)));
                return banners;
            }))
            .runAsync(scope, NO_INPUT)
            .toFuture();
    }

    private static BannerInfo info(String providerId, LspBanner banner) {
        BannerInfo info = new BannerInfo();
        info.provider = providerId;
        info.kind = banner.getKind().name().toLowerCase(Locale.ROOT);
        info.text = plain(banner.getText().get());
        for (LspBanner.Action action : banner.getActions()) {
            info.actions.add(TextWithMnemonic.parse(plain(action.text().get())).getText());
        }
        return info;
    }

    private static String plain(String text) {
        return StringUtil.stripHtml(text, false).replaceAll("\\s+", " ").trim();
    }
}
