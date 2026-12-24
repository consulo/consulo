// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.intention.preview;

public class IntentionPreviewUnsupportedOperationException extends UnsupportedOperationException {
    public IntentionPreviewUnsupportedOperationException() {
        super("It's unexpected to invoke this method on an intention preview calculating.");
    }
}
