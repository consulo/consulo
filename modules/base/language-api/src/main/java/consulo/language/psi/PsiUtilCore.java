/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.language.psi;

import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import com.uber.nullaway.annotations.Contract;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.content.scope.SearchScope;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.ast.ASTNode;
import consulo.language.ast.FileASTNode;
import consulo.language.ast.IElementType;
import consulo.language.ast.TokenSet;
import consulo.language.content.FileIndexFacade;
import consulo.language.file.FileViewProvider;
import consulo.language.file.light.LightVirtualFile;
import consulo.language.psi.meta.PsiMetaData;
import consulo.language.psi.meta.PsiMetaOwner;
import consulo.language.psi.resolve.PsiElementProcessor;
import consulo.language.psi.resolve.PsiScopeProcessor;
import consulo.language.psi.resolve.ResolveState;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.util.lang.StringUtil;
import consulo.language.version.LanguageVersion;
import consulo.logging.Logger;
import consulo.logging.attachment.AttachmentFactory;
import consulo.navigation.ItemPresentation;
import consulo.project.Project;
import consulo.util.dataholder.Key;
import consulo.util.lang.TimeoutUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * @author yole
 */
public class PsiUtilCore {
    private static final Logger LOG = Logger.getInstance(PsiUtilCore.class);
    public static final PsiElement NULL_PSI_ELEMENT = new NullPsiElement();

    private static class NullPsiElement implements PsiElement {
        @Override
        public Project getProject() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public Language getLanguage() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public LanguageVersion getLanguageVersion() {
            throw createException();
        }

        @Override
        public PsiManager getManager() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public PsiElement[] getChildren() {
            throw createException();
        }

        @Override
        public PsiElement getParent() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public @Nullable PsiElement getFirstChild() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public @Nullable PsiElement getLastChild() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public @Nullable PsiElement getNextSibling() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public @Nullable PsiElement getPrevSibling() {
            throw createException();
        }

        @Override
        public PsiFile getContainingFile() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public TextRange getTextRange() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public int getStartOffsetInParent() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public int getTextLength() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public PsiElement findElementAt(int offset) {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public @Nullable PsiReference findReferenceAt(int offset) {
            throw createException();
        }

        @Override
        public int getTextOffset() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public String getText() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public char[] textToCharArray() {
            throw createException();
        }

        @Override
        public PsiElement getNavigationElement() {
            throw createException();
        }

        @Override
        public PsiElement getOriginalElement() {
            throw createException();
        }

        @Override
        public boolean textMatches(CharSequence text) {
            throw createException();
        }

        @Override
        public boolean textMatches(PsiElement element) {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public boolean textContains(char c) {
            throw createException();
        }

        @Override
        public void accept(PsiElementVisitor visitor) {
            throw createException();
        }

        @Override
        public void acceptChildren(PsiElementVisitor visitor) {
            throw createException();
        }

        @Override
        public PsiElement copy() {
            throw createException();
        }

        @Override
        public PsiElement add(PsiElement element) {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public PsiElement addBefore(PsiElement element, @Nullable PsiElement anchor) {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public PsiElement addAfter(PsiElement element, @Nullable PsiElement anchor) {
            throw createException();
        }

        @Override
        public void checkAdd(PsiElement element) {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public PsiElement addRange(PsiElement first, PsiElement last) {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public PsiElement addRangeBefore(PsiElement first, PsiElement last, PsiElement anchor) {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public PsiElement addRangeAfter(PsiElement first, PsiElement last, PsiElement anchor) {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public void delete() {
            throw createException();
        }

        @Override
        public void checkDelete() {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public void deleteChildRange(PsiElement first, PsiElement last) {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public PsiElement replace(PsiElement newElement) {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public boolean isValid() {
            throw createException();
        }

        @Override
        public boolean isWritable() {
            throw createException();
        }

        protected PsiInvalidElementAccessException createException() {
            return new PsiInvalidElementAccessException(this, toString(), null);
        }

        @Override
        public @Nullable PsiReference getReference() {
            throw createException();
        }

        @Override
        public PsiReference[] getReferences() {
            throw createException();
        }

        @Override
        public <T> T getCopyableUserData(Key<T> key) {
            throw createException();
        }

        @Override
        public <T> void putCopyableUserData(Key<T> key, @Nullable T value) {
            throw createException();
        }

        @Override
        public boolean processDeclarations(
            PsiScopeProcessor processor,
            ResolveState state,
            @Nullable PsiElement lastParent,
            PsiElement place
        ) {
            throw createException();
        }

        @Override
        public PsiElement getContext() {
            throw createException();
        }

        @Override
        public boolean isPhysical() {
            throw createException();
        }

        @Override
        public GlobalSearchScope getResolveScope() {
            throw createException();
        }

        @Override
        public SearchScope getUseScope() {
            throw createException();
        }

        @Override
        public ASTNode getNode() {
            throw createException();
        }

        @Override
        public <T> T getUserData(Key<T> key) {
            throw createException();
        }

        @Override
        public <T> void putUserData(Key<T> key, @Nullable T value) {
            throw createException();
        }

        @Override
        public boolean isEquivalentTo(PsiElement another) {
            return this == another;
        }

        @Override
        public String toString() {
            return "NULL_PSI_ELEMENT";
        }
    }

    public static final PsiFile NULL_PSI_FILE = new NullPsiFile();

    private static class NullPsiFile extends NullPsiElement implements PsiFile, PsiElementWithSubtreeChangeNotifier {
        @Override
        public FileASTNode getNode() {
            throw createException();
        }

        @Override
        public PsiDirectory getParent() {
            throw createException();
        }

        @Override
        public VirtualFile getVirtualFile() {
            throw createException();
        }

        @Override
        public PsiDirectory getContainingDirectory() {
            throw createException();
        }

        @Override
        public long getModificationStamp() {
            throw createException();
        }

        @Override
        public PsiFile getOriginalFile() {
            throw createException();
        }

        @Override
        public FileType getFileType() {
            throw createException();
        }

        @Override
        public PsiFile[] getPsiRoots() {
            throw createException();
        }

        @Override
        public FileViewProvider getViewProvider() {
            throw createException();
        }

        @Override
        public void subtreeChanged() {
            throw createException();
        }

        @Override
        public boolean isDirectory() {
            throw createException();
        }

        @Override
        @RequiredReadAction
        public String getName() {
            throw createException();
        }

        @Override
        public boolean processChildren(PsiElementProcessor<PsiFileSystemItem> processor) {
            throw createException();
        }

        @Override
        public @Nullable ItemPresentation getPresentation() {
            throw createException();
        }

        @Override
        public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
            return Navigatable.uiNavigation(request -> {
                throw createException();
            });
        }

        @Override
        @RequiredReadAction
        public NavigateOptions calcNavigateOptions() {
            throw createException();
        }

        @Override
        public void checkSetName(String name) throws IncorrectOperationException {
            throw createException();
        }

        @Override
        @RequiredWriteAction
        public PsiElement setName(String name) throws IncorrectOperationException {
            throw createException();
        }

        @Override
        public String toString() {
            return "NULL_PSI_FILE";
        }
    }

    public static PsiElement[] toPsiElementArray(Collection<? extends PsiElement> collection) {
        if (collection.isEmpty()) {
            return PsiElement.EMPTY_ARRAY;
        }
        //noinspection SSBasedInspection
        return collection.toArray(new PsiElement[collection.size()]);
    }

    public static Language getNotAnyLanguage(@Nullable ASTNode node) {
        if (node == null) {
            return Language.ANY;
        }

        Language lang = node.getElementType().getLanguage();
        return lang == Language.ANY ? getNotAnyLanguage(node.getTreeParent()) : lang;
    }

    @RequiredReadAction
    public static @Nullable VirtualFile getVirtualFile(@Nullable PsiElement element) {
        // optimisation: call isValid() on file only to reduce walks up and down
        if (element == null) {
            return null;
        }
        if (element instanceof PsiFileSystemItem fileSystemItem) {
            return element.isValid() ? fileSystemItem.getVirtualFile() : null;
        }
        PsiFile containingFile = element.getContainingFile();
        if (containingFile == null || !containingFile.isValid()) {
            return null;
        }

        VirtualFile file = containingFile.getVirtualFile();
        if (file == null) {
            PsiFile originalFile = containingFile.getOriginalFile();
            if (originalFile != containingFile && originalFile.isValid()) {
                file = originalFile.getVirtualFile();
            }
        }
        return file;
    }

    @RequiredReadAction
    public static int compareElementsByPosition(PsiElement element1, PsiElement element2) {
        if (element1 != null && element2 != null) {
            PsiFile psiFile1 = element1.getContainingFile();
            PsiFile psiFile2 = element2.getContainingFile();
            if (Objects.equals(psiFile1, psiFile2)) {
                return element1.getTextRange().getStartOffset() - element2.getTextRange().getStartOffset();
            }
            else if (psiFile1 != null && psiFile2 != null) {
                String name1 = psiFile1.getName();
                String name2 = psiFile2.getName();
                return name1.compareToIgnoreCase(name2);
            }
        }
        return 0;
    }

    @RequiredReadAction
    public static boolean hasErrorElementChild(PsiElement element) {
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof PsiErrorElement) {
                return true;
            }
        }
        return false;
    }

    @RequiredReadAction
    public static PsiElement getElementAtOffset(PsiFile file, int offset) {
        PsiElement elt = file.findElementAt(offset);
        if (elt == null && offset > 0) {
            elt = file.findElementAt(offset - 1);
        }
        if (elt == null) {
            return file;
        }
        return elt;
    }

    public static @Nullable PsiFile getTemplateLanguageFile(PsiElement element) {
        if (element == null) {
            return null;
        }
        PsiFile containingFile = element.getContainingFile();
        if (containingFile == null) {
            return null;
        }

        FileViewProvider viewProvider = containingFile.getViewProvider();
        return viewProvider.getPsi(viewProvider.getBaseLanguage());
    }

    public static PsiFile[] toPsiFileArray(Collection<? extends PsiFile> collection) {
        if (collection.isEmpty()) {
            return PsiFile.EMPTY_ARRAY;
        }
        //noinspection SSBasedInspection
        return collection.toArray(new PsiFile[collection.size()]);
    }

    /**
     * @return name for element using element structure info
     */
    @RequiredReadAction
    public static @Nullable String getName(PsiElement element) {
        String name = null;
        if (element instanceof PsiMetaOwner metaOwner) {
            PsiMetaData data = metaOwner.getMetaData();
            if (data != null) {
                name = data.getName(element);
            }
        }
        if (name == null && element instanceof PsiNamedElement namedElem) {
            name = namedElem.getName();
        }
        return name;
    }

    public static String getQualifiedNameAfterRename(String qName, String newName) {
        if (qName == null) {
            return newName;
        }
        int index = qName.lastIndexOf('.');
        return index < 0 ? newName : qName.substring(0, index + 1) + newName;
    }

    @RequiredReadAction
    public static Language getDialect(PsiElement element) {
        return narrowLanguage(element.getLanguage(), Objects.requireNonNull(element.getContainingFile()).getLanguage());
    }

    protected static Language narrowLanguage(Language language, Language candidate) {
        if (candidate.isKindOf(language)) {
            return candidate;
        }
        return language;
    }

    @RequiredReadAction
    public static void ensureValid(PsiElement element) {
        if (!element.isValid()) {
            TimeoutUtil.sleep(1); // to see if processing in another thread suddenly makes the element valid again (which is a bug)
            if (element.isValid()) {
                LOG.error("PSI resurrected: " + element + " of " + element.getClass());
                return;
            }
            throw new PsiInvalidElementAccessException(element);
        }
    }

    /**
     * Tries to find PSI file for a virtual file and throws assertion error with debug info if it is null.
     */
    @RequiredReadAction
    public static PsiFile getPsiFile(Project project, VirtualFile file) {
        PsiManager psiManager = PsiManager.getInstance(project);
        PsiFile psi = psiManager.findFile(file);
        if (psi != null) {
            return psi;
        }
        FileType fileType = file.getFileType();
        FileViewProvider viewProvider = psiManager.findViewProvider(file);
        Document document = FileDocumentManager.getInstance().getDocument(file);
        boolean ignored = !(file instanceof LightVirtualFile) && FileTypeRegistry.getInstance().isFileIgnored(file);
        VirtualFile vDir = file.getParent();
        PsiDirectory psiDir = vDir == null ? null : PsiManager.getInstance(project).findDirectory(vDir);
        FileIndexFacade indexFacade = FileIndexFacade.getInstance(project);
        StringBuilder sb = new StringBuilder();
        sb.append("valid=").append(file.isValid())
            .append(" isDirectory=").append(file.isDirectory())
            .append(" hasDocument=").append(document != null)
            .append(" length=").append(file.getLength());
        sb.append("\nproject=").append(project.getName())
            .append(" default=").append(project.isDefault())
            .append(" open=").append(project.isOpen());
        sb.append("\nfileType=").append(fileType.getId()).append("/").append(fileType.getClass().getName());
        sb.append("\nisIgnored=").append(ignored);
        sb.append(" underIgnored=").append(indexFacade.isUnderIgnored(file));
        sb.append(" inLibrary=").append(indexFacade.isInLibrarySource(file) || indexFacade.isInLibraryClasses(file));
        sb.append(" parentDir=").append(vDir == null ? "no-vfs" : vDir.isDirectory() ? "has-vfs-dir" : "has-vfs-file")
            .append("/").append(psiDir == null ? "no-psi" : "has-psi");
        sb.append("\nviewProvider=").append(viewProvider == null ? "null" : viewProvider.getClass().getName());
        if (viewProvider != null) {
            List<PsiFile> files = viewProvider.getAllFiles();
            sb.append(" language=").append(viewProvider.getBaseLanguage().getID());
            sb.append(" physical=").append(viewProvider.isPhysical());
            sb.append(" rootCount=").append(files.size());
            for (PsiFile o : files) {
                sb.append("\n  root=").append(o.getLanguage().getID()).append("/").append(o.getClass().getName());
            }
        }
        LOG.error("no PSI for file '" + file.getName() + "'", AttachmentFactory.get().create(file.getPresentableUrl(), sb.toString()));
        throw new AssertionError();
    }

    /**
     * @deprecated use CompletionUtil#getOriginalElement where appropriate instead
     */
    @RequiredReadAction
    public static <T extends PsiElement> @Nullable T getOriginalElement(T psiElement, Class<? extends T> elementClass) {
        PsiFile psiFile = Objects.requireNonNull(psiElement.getContainingFile());
        PsiFile originalFile = psiFile.getOriginalFile();
        if (originalFile == psiFile) {
            return psiElement;
        }
        TextRange range = psiElement.getTextRange();
        PsiElement element = originalFile.findElementAt(range.getStartOffset());
        int maxLength = range.getLength();
        T parent = PsiTreeUtil.getParentOfType(element, elementClass, false);
        T next = parent;
        while (next != null && next.getTextLength() <= maxLength) {
            parent = next;
            next = PsiTreeUtil.getParentOfType(next, elementClass, true);
        }
        return parent;
    }

    public static Project getProjectInReadAction(PsiElement element) {
        return Application.get().runReadAction((Supplier<Project>) element::getProject);
    }

    @Contract("null -> null; !null -> !null")
    public static @Nullable IElementType getElementType(@Nullable ASTNode node) {
        return node == null ? null : node.getElementType();
    }

    @Contract("null -> null; !null -> !null")
    public static @Nullable IElementType getElementType(@Nullable PsiElement element) {
        return element == null ? null : getElementType(element.getNode());
    }

    @RequiredReadAction
    public static Language getLanguageAtOffset(PsiFile file, int offset) {
        PsiElement elt = file.findElementAt(offset);
        if (elt == null) {
            return file.getLanguage();
        }
        if (elt instanceof PsiWhiteSpace) {
            int decremented = elt.getTextRange().getStartOffset() - 1;
            if (decremented >= 0) {
                return getLanguageAtOffset(file, decremented);
            }
        }
        return findLanguageFromElement(elt);
    }

    @RequiredReadAction
    public static Language findLanguageFromElement(PsiElement elt) {
        if (elt.getFirstChild() == null) { //is leaf
            PsiElement parent = elt.getParent();
            if (parent != null) {
                return parent.getLanguage();
            }
        }

        return elt.getLanguage();
    }

    @RequiredReadAction
    public static LanguageVersion findLanguageVersionFromElement(PsiElement elt) {
        if (elt.getFirstChild() == null) { //is leaf
            PsiElement parent = elt.getParent();
            if (parent != null) {
                return parent.getLanguageVersion();
            }
        }

        return elt.getLanguageVersion();
    }

    @RequiredReadAction
    public static PsiFile[] virtualToPsiFiles(VirtualFile[] files, Project project) {
        PsiManager manager = PsiManager.getInstance(project);
        List<PsiFile> result = new ArrayList<>();
        for (VirtualFile virtualFile : files) {
            PsiFile psiFile = manager.findFile(virtualFile);
            if (psiFile != null) {
                result.add(psiFile);
            }
        }
        return PsiUtilCore.toPsiFileArray(result);
    }

    @RequiredReadAction
    public static PsiFile[] virtualToPsiFiles(List<VirtualFile> files, Project project) {
        PsiManager manager = PsiManager.getInstance(project);
        List<PsiFile> result = new ArrayList<>();
        for (VirtualFile virtualFile : files) {
            PsiFile psiFile = manager.findFile(virtualFile);
            if (psiFile != null) {
                result.add(psiFile);
            }
        }
        return PsiUtilCore.toPsiFileArray(result);
    }

    @RequiredReadAction
    public static @Nullable PsiFileSystemItem findFileSystemItem(@Nullable Project project, @Nullable VirtualFile file) {
        if (project == null || file == null || project.isDisposed() || !file.isValid()) {
            return null;
        }
        PsiManager psiManager = PsiManager.getInstance(project);
        return file.isDirectory() ? psiManager.findDirectory(file) : psiManager.findFile(file);
    }

    /**
     * Get all siblings of {@code element} that are accepted by {@code checkSibling}
     * which are separated by whitespace ({@link PsiWhiteSpace} or anything in {@code whitespaceTokens}) containing at most one line break.
     * A sibling accepted by {@code isBarrier} stops the search and is not included; {@code element} itself is excluded when it is a barrier.
     * <p>
     */
    @RequiredReadAction
    public static List<PsiElement> getNotSoDistantSimilarSiblings(
        PsiElement element,
        TokenSet whitespaceTokens,
        Predicate<PsiElement> checkSibling,
        Predicate<PsiElement> isBarrier
    ) {
        if (!checkSibling.test(element)) {
            throw new IllegalArgumentException("Element is not accepted by checkSibling: " + element);
        }

        List<PsiElement> previous = processNotSoDistantSiblings(element, false, whitespaceTokens, checkSibling, isBarrier);
        Collections.reverse(previous);

        List<PsiElement> result = new ArrayList<>(previous);
        if (!isBarrier.test(element)) {
            result.add(element);
        }
        result.addAll(processNotSoDistantSiblings(element, true, whitespaceTokens, checkSibling, isBarrier));
        return result;
    }

    @RequiredReadAction
    private static List<PsiElement> processNotSoDistantSiblings(
        PsiElement element,
        boolean next,
        TokenSet whitespaceTokens,
        Predicate<PsiElement> checkSibling,
        Predicate<PsiElement> isBarrier
    ) {
        List<PsiElement> result = new ArrayList<>();
        int newLinesBetweenSiblingsCount = 0;

        PsiElement sibling = element;
        while (true) {
            sibling = next ? sibling.getNextSibling() : sibling.getPrevSibling();
            if (sibling == null) {
                break;
            }
            if (checkSibling.test(sibling)) {
                if (isBarrier.test(sibling)) {
                    break;
                }
                newLinesBetweenSiblingsCount = 0;
                result.add(sibling);
            }
            else if (sibling instanceof PsiWhiteSpace || whitespaceTokens.contains(getElementType(sibling))) {
                newLinesBetweenSiblingsCount += StringUtil.countChars(sibling.getText(), '\n');
                if (newLinesBetweenSiblingsCount > 1) {
                    break;
                }
            }
            else {
                break;
            }
        }
        return result;
    }
}
