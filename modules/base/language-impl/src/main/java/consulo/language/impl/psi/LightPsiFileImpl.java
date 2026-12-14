/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.language.impl.psi;

import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.content.scope.SearchScope;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.ast.FileASTNode;
import consulo.language.file.FileViewProvider;
import consulo.language.impl.internal.psi.PsiFileImplUtil;
import consulo.language.impl.internal.psi.PsiManagerImpl;
import consulo.language.impl.internal.psi.SharedPsiElementImplUtil;
import consulo.language.psi.*;
import consulo.language.psi.resolve.PsiElementProcessor;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.CharArrayUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

public abstract class LightPsiFileImpl extends PsiElementBase implements PsiFileEx, PsiElementWithSubtreeChangeNotifier {
    private static final Logger LOG = Logger.getInstance(LightPsiFileImpl.class);
    private PsiFile myOriginalFile = null;
    private boolean myExplicitlySetAsValid = false;
    private boolean myInvalidated = false;
    private final FileViewProvider myViewProvider;
    private final PsiManagerImpl myManager;
    private final Language myLanguage;

    public LightPsiFileImpl(FileViewProvider provider, Language language) {
        myViewProvider = provider;
        myManager = (PsiManagerImpl) provider.getManager();
        myLanguage = language;
    }

    @Override
    public VirtualFile getVirtualFile() {
        return getViewProvider().isEventSystemEnabled() ? getViewProvider().getVirtualFile() : null;
    }

    @Override
    public boolean processChildren(PsiElementProcessor<PsiFileSystemItem> processor) {
        return true;
    }

    @Override
    @RequiredReadAction
    public boolean isValid() {
        if (myInvalidated) {
            return false;
        }
        if (!getViewProvider().isPhysical() || myExplicitlySetAsValid) {
            return true; // "dummy" file
        }
        return getViewProvider().getVirtualFile().isValid();
    }

    public void setIsValidExplicitly(boolean b) {
        LOG.assertTrue(getApplication().isUnitTestMode());
        myExplicitlySetAsValid = b;
    }

    @RequiredReadAction
    @Override
    public String getText() {
        return getViewProvider().getContents().toString();
    }

    @Override
    public long getModificationStamp() {
        return getViewProvider().getModificationStamp();
    }

    @Override
    public void subtreeChanged() {
        clearCaches();
        getViewProvider().rootChanged(this);
    }

    @Override
    public abstract void clearCaches();

    @Override
    @RequiredReadAction
    @SuppressWarnings({"CloneDoesntDeclareCloneNotSupportedException"})
    protected LightPsiFileImpl clone() {
        FileViewProvider provider = getViewProvider().clone();
        LightPsiFileImpl clone = (LightPsiFileImpl) provider.getPsi(getLanguage());

        copyCopyableDataTo(clone);

        if (getViewProvider().isEventSystemEnabled()) {
            clone.myOriginalFile = this;
        }
        else if (myOriginalFile != null) {
            clone.myOriginalFile = myOriginalFile;
        }
        return clone;
    }

    @Override
    @RequiredReadAction
    public String getName() {
        return getViewProvider().getVirtualFile().getName();
    }

    @Override
    @RequiredWriteAction
    public PsiElement setName(String name) throws IncorrectOperationException {
        checkSetName(name);
        subtreeChanged();
        return PsiFileImplUtil.setName(this, name);
    }

    @Override
    @RequiredUIAccess
    public void checkSetName(String name) throws IncorrectOperationException {
        if (!getViewProvider().isEventSystemEnabled()) {
            return;
        }
        PsiFileImplUtil.checkSetName(this, name);
    }

    @Override
    @RequiredReadAction
    public PsiDirectory getParent() {
        return getContainingDirectory();
    }

    @Override
    @RequiredReadAction
    public PsiDirectory getContainingDirectory() {
        VirtualFile parentFile = getViewProvider().getVirtualFile().getParent();
        if (parentFile == null) {
            return null;
        }
        return getManager().findDirectory(parentFile);
    }

    @RequiredReadAction
    public @Nullable PsiDirectory getParentDirectory() {
        return getContainingDirectory();
    }

    @Override
    public PsiFile getContainingFile() {
        return this;
    }

    @RequiredWriteAction
    @Override
    public void delete() throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @Override
    public void checkDelete() throws IncorrectOperationException {
        if (!getViewProvider().isEventSystemEnabled()) {
            throw new IncorrectOperationException();
        }
        CheckUtil.checkWritable(this);
    }

    @Override
    public PsiFile getOriginalFile() {
        return myOriginalFile == null ? this : myOriginalFile;
    }

    public void setOriginalFile(PsiFile originalFile) {
        myOriginalFile = originalFile.getOriginalFile();
    }

    @Override
    public PsiFile[] getPsiRoots() {
        return new PsiFile[]{this};
    }

    @Override
    public boolean isPhysical() {
        return getViewProvider().isEventSystemEnabled();
    }

    @Override
    @RequiredReadAction
    public Language getLanguage() {
        return myLanguage;
    }

    @Override
    public FileViewProvider getViewProvider() {
        return myViewProvider;
    }

    @Override
    @RequiredReadAction
    public PsiManager getManager() {
        return myManager;
    }

    @Override
    @RequiredReadAction
    public Project getProject() {
        return getManager().getProject();
    }

    @Override
    @RequiredReadAction
    public void acceptChildren(PsiElementVisitor visitor) {
        PsiElement child = getFirstChild();
        while (child != null) {
            PsiElement nextSibling = child.getNextSibling();
            child.accept(visitor);
            child = nextSibling;
        }
    }

    @Override
    @RequiredReadAction
    public final synchronized PsiElement copy() {
        return clone();
    }

    @Override
    public final void checkAdd(PsiElement element) throws IncorrectOperationException {
        CheckUtil.checkWritable(this);
    }

    @Override
    public synchronized PsiReference[] getReferences() {
        return SharedPsiElementImplUtil.getReferences(this);
    }

    @Override
    public SearchScope getUseScope() {
        return ResolveScopeManager.getElementUseScope(this);
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return PsiNavigationSupport.getInstance().navigateAsync(this);
    }

    @Override
    @RequiredReadAction
    public synchronized PsiElement findElementAt(int offset) {
        return getViewProvider().findElementAt(offset);
    }

    @Override
    @RequiredReadAction
    public synchronized PsiReference findReferenceAt(int offset) {
        return getViewProvider().findReferenceAt(offset);
    }

    @Override
    @RequiredReadAction
    public char[] textToCharArray() {
        return CharArrayUtil.fromSequence(getViewProvider().getContents());
    }

    @Override
    public boolean isContentsLoaded() {
        return true;
    }

    @Override
    public void onContentReload() {
    }

    @Override
    public boolean isWritable() {
        return getViewProvider().getVirtualFile().isWritable();
    }

    @Override
    @RequiredReadAction
    public abstract PsiElement[] getChildren();

    @Override
    @RequiredReadAction
    public PsiElement getFirstChild() {
        PsiElement[] children = getChildren();
        return children.length == 0 ? null : children[0];
    }

    @Override
    @RequiredReadAction
    public PsiElement getLastChild() {
        PsiElement[] children = getChildren();
        return children.length == 0 ? null : children[children.length - 1];
    }

    @Override
    @RequiredReadAction
    public TextRange getTextRange() {
        return new TextRange(0, getTextLength());
    }

    @Override
    @RequiredReadAction
    public int getStartOffsetInParent() {
        return 0;
    }

    @Override
    @RequiredReadAction
    public int getTextLength() {
        return getViewProvider().getContents().length();
    }

    @Override
    public int getTextOffset() {
        return 0;
    }

    @Override
    @RequiredReadAction
    public boolean textMatches(PsiElement element) {
        return textMatches(element.getText());
    }

    @Override
    @RequiredReadAction
    public boolean textMatches(CharSequence text) {
        return text.equals(getViewProvider().getContents());
    }

    @RequiredReadAction
    @Override
    public boolean textContains(char c) {
        return getText().indexOf(c) >= 0;
    }

    @Override
    public PsiElement add(PsiElement element) throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @RequiredWriteAction
    @Override
    public PsiElement addBefore(PsiElement element, PsiElement anchor) throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @Override
    @RequiredWriteAction
    public PsiElement addAfter(PsiElement element, PsiElement anchor) throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @Override
    @RequiredWriteAction
    public PsiElement addRange(PsiElement first, PsiElement last) throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @Override
    @RequiredWriteAction
    public final PsiElement addRangeBefore(PsiElement first, PsiElement last, PsiElement anchor)
        throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @Override
    @RequiredWriteAction
    public final PsiElement addRangeAfter(PsiElement first, PsiElement last, PsiElement anchor)
        throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @Override
    @RequiredWriteAction
    public void deleteChildRange(PsiElement first, PsiElement last) throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @Override
    @RequiredWriteAction
    public PsiElement replace(PsiElement newElement) throws IncorrectOperationException {
        throw new IncorrectOperationException("Not implemented");
    }

    @Override
    public FileASTNode getNode() {
        return null;
    }

    public abstract LightPsiFileImpl copyLight(FileViewProvider viewProvider);

    @Override
    public PsiElement getContext() {
        return FileContextUtil.getFileContext(this);
    }

    @Override
    public void markInvalidated() {
        myInvalidated = true;
    }
}
