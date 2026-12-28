// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.openapi.vfs.encoding;

import consulo.ide.localize.IdeLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageBoxes;
import consulo.ui.MessageButtonRole;
import consulo.ui.UIAccess;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.ref.SimpleReference;
import consulo.virtualFileSystem.RawFileLoader;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.nio.charset.Charset;
import java.util.concurrent.CompletableFuture;

/**
 * Asks what to do with a file whose content does not fit the encoding which was chosen for it.
 */
final class IncompatibleEncodingQuestion {
    enum Answer {
        /**
         * Read the file again in the new encoding.
         */
        RELOAD,
        /**
         * Write the text to the file in the new encoding.
         */
        CONVERT,
        CANCEL
    }

    private final VirtualFile myFile;
    private final Charset myCharset;
    private final EncodingUtil.Magic8 mySafeToReload;
    private final EncodingUtil.Magic8 mySafeToConvert;

    IncompatibleEncodingQuestion(
        VirtualFile file,
        Charset charset,
        EncodingUtil.Magic8 safeToReload,
        EncodingUtil.Magic8 safeToConvert
    ) {
        myFile = file;
        myCharset = charset;
        mySafeToReload = safeToReload;
        mySafeToConvert = safeToConvert;
    }

    @RequiredUIAccess
    CompletableFuture<Answer> askAsync(@Nullable Window owner) {
        MessageBoxBuilder<Answer> builder = MessageBoxBuilder.<Answer>create()
            .asQuestion()
            .title(IdeLocalize.incompatibleEncodingQuestionTitle(myFile.getName(), myCharset.displayName()))
            .text(IdeLocalize.dialogMessageIncompatibleEncoding(myCharset.displayName(), myFile.getName()))
            .richText()
            .button(MessageButtonRole.YES, IdeLocalize.buttonReload(), Answer.RELOAD);
        if (!RawFileLoader.getInstance().isTooLarge(myFile.getLength())) {
            builder.button(MessageButtonRole.NO, IdeLocalize.buttonConvert(), Answer.CONVERT);
        }
        builder.button(MessageButtonRole.CANCEL, Answer.CANCEL).asDefaultButton().asExitButton();

        return builder.showAsync(owner).thenComposeAsync(answer -> confirm(answer, owner), UIAccess.current());
    }

    @RequiredUIAccess
    private CompletableFuture<Answer> confirm(Answer answer, @Nullable Window owner) {
        if (answer == Answer.RELOAD && mySafeToReload == EncodingUtil.Magic8.NO_WAY) {
            return confirmReload(owner);
        }
        if (answer == Answer.CONVERT && mySafeToConvert == EncodingUtil.Magic8.NO_WAY) {
            return confirmConvert(owner);
        }
        return CompletableFuture.completedFuture(answer);
    }

    @RequiredUIAccess
    private CompletableFuture<Answer> confirmReload(@Nullable Window owner) {
        SimpleReference<Charset> current = SimpleReference.create();
        EncodingUtil.FailReason reason = EncodingUtil.checkCanReload(myFile, current);
        String explanation = "<br><br>" +
            (reason == null ? "" : EncodingUtil.reasonToString(reason, myFile).get() + "<br>") +
            (current.isNull() ? "" : IdeLocalize.incompatibleEncodingCurrent(current.get().displayName()).get());

        if (myFile.getBOM() != null) {
            return MessageBoxes.okError(
                    IdeLocalize.dialogTitleFile0CanTBeReloaded(myFile.getName(), myCharset.displayName(), explanation)
                )
                .title(IdeLocalize.incompatibleEncodingDialogTitle(myCharset.displayName()))
                .richText()
                .showAsync(owner)
                .thenApply(ignored -> Answer.CANCEL);
        }

        return confirm(
            IdeLocalize.dialogTitleFile0MostLikelyIsnTStored(myFile.getName(), myCharset.displayName(), explanation),
            IdeLocalize.buttonReloadAnyway(),
            Answer.RELOAD,
            owner
        );
    }

    @RequiredUIAccess
    private CompletableFuture<Answer> confirmConvert(@Nullable Window owner) {
        EncodingUtil.FailReason reason = EncodingUtil.checkCanConvert(myFile);
        LocalizeValue explanation = reason == null
            ? IdeLocalize.encodingUnsupportedCharactersMessage(myCharset.displayName())
            : EncodingUtil.reasonToString(reason, myFile);

        return confirm(
            LocalizeValue.join(
                IdeLocalize.encodingDoNotConvertMessage(myCharset.displayName()),
                LocalizeValue.of("<br><br>"),
                explanation
            ),
            IdeLocalize.buttonConvertAnyway(),
            Answer.CONVERT,
            owner
        );
    }

    @RequiredUIAccess
    private CompletableFuture<Answer> confirm(LocalizeValue text, LocalizeValue buttonText, Answer answer, @Nullable Window owner) {
        return MessageBoxBuilder.<Answer>create()
            .asWarning()
            .title(IdeLocalize.incompatibleEncodingDialogTitle(myCharset.displayName()))
            .text(text)
            .richText()
            .button(MessageButtonRole.YES, buttonText, answer)
            .button(MessageButtonRole.CANCEL, Answer.CANCEL)
            .asDefaultButton()
            .asExitButton()
            .showAsync(owner);
    }
}
