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
package consulo.web.ui.impl.internal.image;

import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.logging.Logger;
import consulo.ui.image.Image;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;

/**
 * An image whose answer is computed, not loaded - the evaluator goes through the psi under a read lock, so it never
 * runs on the ui thread. A component shows the base until the answer is there and is then updated from the server,
 * see {@link WebDeferredImageElement}. Where only an url can be given, the servlet waits for the answer.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class WebDeferredImageImpl extends WebAsyncImageImpl {
    private static final Logger LOG = Logger.getInstance(WebDeferredImageImpl.class);

    private static class ExecutorHolder {
        private static final ExecutorService EXECUTOR =
            AppExecutorUtil.createBoundedApplicationPoolExecutor("Web Icon Calculating Pool", 1);
    }

    public WebDeferredImageImpl(Image base, Supplier<Image> imageSupplier) {
        super(base, () -> CompletableFuture.supplyAsync(() -> evaluate(base, imageSupplier), ExecutorHolder.EXECUTOR));
    }

    private static Image evaluate(Image base, Supplier<Image> imageSupplier) {
        try {
            Image image = imageSupplier.get();
            return image == null ? base : image;
        }
        catch (Throwable e) {
            LOG.warn(e);
            return base;
        }
    }

    private Image current() {
        Image loaded = getLoaded();
        return loaded == null ? getBase() : loaded;
    }

    @Override
    public int getWidth() {
        return current().getWidth();
    }

    @Override
    public int getHeight() {
        return current().getHeight();
    }
}
