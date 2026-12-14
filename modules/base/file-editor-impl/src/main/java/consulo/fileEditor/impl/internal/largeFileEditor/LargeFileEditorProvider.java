// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.fileEditor.impl.internal.largeFileEditor;

import org.jspecify.annotations.Nullable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.fileEditor.FileEditorRequest;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorPolicy;
import consulo.fileEditor.FileEditorProvider;
import consulo.fileEditor.FileEditorState;
import consulo.fileEditor.text.TextEditorProvider;
import consulo.project.Project;
import consulo.util.jdom.JDOMUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.RawFileLoaderHelper;
import consulo.virtualFileSystem.VirtualFile;
import org.jdom.Element;

@ExtensionImpl(id = LargeFileEditorProvider.PROVIDER_ID)
public final class LargeFileEditorProvider implements FileEditorProvider<FileEditorRequest<VirtualFile>>, DumbAware {
    public static final String PROVIDER_ID = "LargeFileEditorProvider";

    private static final String CARET_PAGE_NUMBER_ATTR = "caret-page-number";
    private static final String CARET_PAGE_SYMBOL_OFFSET_ATTR = "caret-page-symbol-offset";

    @Override
    public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<VirtualFile>> acceptAsync() {
        return FileEditorProvider.acceptIf(request -> {
            VirtualFile file = request.file();
            return TextEditorProvider.isTextFile(file)
                && RawFileLoaderHelper.isTooLargeForContentLoading(file)
                && !file.getFileType().isBinary()
                && file.isInLocalFileSystem() ? request : null;
        });
    }

    @Override
    public FileEditor create(FileEditorRequest<VirtualFile> request) {
        return new LargeFileEditorImpl(request.project(), request.file());
    }

    @Override
    public String getEditorTypeId() {
        return PROVIDER_ID;
    }

    @Override
    public FileEditorPolicy getPolicy() {
        return FileEditorPolicy.HIDE_DEFAULT_EDITOR;
    }

    @Override
    public void writeState(FileEditorState state, Project project, Element targetElement) {
        if (state instanceof LargeFileEditorState) {
            targetElement.setAttribute(CARET_PAGE_NUMBER_ATTR,
                Long.toString(((LargeFileEditorState) state).caretPageNumber));
            targetElement.setAttribute(CARET_PAGE_SYMBOL_OFFSET_ATTR,
                Integer.toString(((LargeFileEditorState) state).caretSymbolOffsetInPage));
        }
    }

    @Override
    public FileEditorState readState(Element sourceElement, Project project, VirtualFile file) {
        LargeFileEditorState state = new LargeFileEditorState();
        if (JDOMUtil.isEmpty(sourceElement)) {
            return state;
        }
        state.caretPageNumber = StringUtil.parseLong(sourceElement.getAttributeValue(CARET_PAGE_NUMBER_ATTR), 0);
        state.caretSymbolOffsetInPage = StringUtil.parseInt(sourceElement.getAttributeValue(CARET_PAGE_SYMBOL_OFFSET_ATTR), 0);
        return state;
    }
}
