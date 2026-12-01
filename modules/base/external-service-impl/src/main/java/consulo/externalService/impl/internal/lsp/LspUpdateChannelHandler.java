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

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.externalService.update.UpdateChannel;
import consulo.externalService.update.UpdateSettings;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import jakarta.inject.Inject;

import java.util.concurrent.CompletableFuture;

/**
 * Sets the channel plugins and builds of the server come from: the client picks it, the server follows.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
@ExtensionImpl
public class LspUpdateChannelHandler implements LspMethodHandler<UpdateChannelParams> {
    private final Application myApplication;

    @Inject
    public LspUpdateChannelHandler(Application application) {
        myApplication = application;
    }

    @Override
    public String getMethod() {
        return "consulo/updates/setChannel";
    }

    @Override
    public Class<UpdateChannelParams> getParamsClass() {
        return UpdateChannelParams.class;
    }

    @Override
    public CompletableFuture<Boolean> handle(LspRequestContext context, UpdateChannelParams params) {
        UpdateChannel channel;
        try {
            channel = UpdateChannel.valueOf(params.channel);
        }
        catch (IllegalArgumentException e) {
            return CompletableFuture.failedFuture(new LspResponseException(LspErrorCodes.REQUEST_FAILED, "No channel " + params.channel));
        }

        UpdateSettings settings = myApplication.getInstance(UpdateSettings.class);
        boolean changed = settings.getChannel() != channel;
        if (changed) {
            settings.setChannel(channel);
            LspPluginSession.of(context, myApplication).channelChanged();
        }
        return CompletableFuture.completedFuture(changed);
    }
}
