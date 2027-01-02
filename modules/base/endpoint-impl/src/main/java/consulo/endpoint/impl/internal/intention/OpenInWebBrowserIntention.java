// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.endpoint.impl.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.component.util.Iconable;
import consulo.endpoint.intention.EndpointIntentionPriorityComparableAction;
import consulo.endpoint.localize.EndpointLocalize;
import consulo.endpoint.url.UrlConstants;
import consulo.endpoint.url.UrlResolveRequest;
import consulo.endpoint.url.reference.UrlPathReference;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.HighPriorityAction;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.impl.psi.path.WebReference;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiReference;
import consulo.language.psi.PsiReferenceUtil;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.image.Image;
import consulo.webBrowser.BrowserUtil;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

@ExtensionImpl
public class OpenInWebBrowserIntention extends IntentionTool {
    private static final class OpenInWebBrowserFix
        implements LocalQuickFix, Iconable, HighPriorityAction, EndpointIntentionPriorityComparableAction {
        @Override
        public LocalizeValue getName() {
            return EndpointLocalize.microservicesOpenInWebBrowserIntentionText();
        }

        @Override
        public Image getIcon(int flags) {
            return PlatformIconGroup.runconfigurationsWeb_app();
        }

        @Override
        public boolean startInWriteAction() {
            return false;
        }

        @Override
        @RequiredReadAction
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            PsiElement element = descriptor.getPsiElement();
            if (element == null) {
                return;
            }
            UrlPathReference urlPathReference = null;
            for (UrlPathReference reference : findUrlPathReferences(element)) {
                if (reference.isAtEnd()) {
                    urlPathReference = reference;
                    break;
                }
            }
            if (urlPathReference == null) {
                return;
            }
            Iterator<UrlResolveRequest> requests = urlPathReference.getContext().getResolveRequests().iterator();
            if (!requests.hasNext()) {
                return;
            }
            UrlResolveRequest request = requests.next();

            String scheme = request.getSchemeHint() != null ? request.getSchemeHint() : UrlConstants.HTTP_SCHEME;
            String authority = request.getAuthorityHint() != null ? request.getAuthorityHint() : UrlConstants.LOCALHOST;
            String path = request.getPath().getPresentation();

            BrowserUtil.browse(scheme + authority + path);
        }

        @Override
        public int getEndpointActionPriority() {
            return 0;
        }
    }

    @Override
    public String getId() {
        return "platform.open.in.web.browser";
    }

    @Override
    public LocalizeValue getName() {
        return EndpointLocalize.microservicesOpenInWebBrowserIntentionFamilyName();
    }

    @Override
    public LocalizeValue getDescription() {
        return EndpointLocalize.microservicesOpenInWebBrowserIntentionDescription();
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{EndpointLocalize.microservicesIntentionCategory()};
    }

    @Override
    @RequiredReadAction
    public void buildFixes(IntentionContext context, IntentionHolder holder) {
        PsiElement element = IntentionContext.canModify(context.file()) ? context.findLeaf() : null;
        if (element != null && !findUrlPathReferences(element).isEmpty()) {
            holder.registerFix(element, new OpenInWebBrowserFix());
        }
    }

    @RequiredReadAction
    private static List<UrlPathReference> findUrlPathReferences(PsiElement element) {
        List<UrlPathReference> result = new ArrayList<>();
        PsiElement current = element;
        for (int i = 0; i < 3 && current != null; i++) {
            if (WebReference.isWebReferenceWorthy(current)) {
                for (PsiReference reference : current.getReferences()) {
                    UrlPathReference urlPathReference = PsiReferenceUtil.findReferenceOfClass(reference, UrlPathReference.class);
                    if (urlPathReference != null) {
                        result.add(urlPathReference);
                    }
                }
            }
            current = current instanceof PsiFile ? null : current.getParent();
        }
        return result;
    }
}
