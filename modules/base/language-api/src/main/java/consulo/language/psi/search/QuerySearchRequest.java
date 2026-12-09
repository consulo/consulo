// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.psi.search;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.ReadActionProcessor;
import consulo.application.util.query.Query;
import consulo.language.psi.PsiReference;

import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * @author peter
 */
public class QuerySearchRequest {
    public final Query<PsiReference> query;
    public final SearchRequestCollector collector;
    public final Predicate<? super PsiReference> processor;

    public QuerySearchRequest(
        Query<PsiReference> query,
        final SearchRequestCollector collector,
        boolean inReadAction,
        final BiPredicate<? super PsiReference, ? super SearchRequestCollector> processor
    ) {
        this.query = query;
        this.collector = collector;
        if (inReadAction) {
            this.processor = new ReadActionProcessor<>() {
                @RequiredReadAction
                @Override
                public boolean processInReadAction(PsiReference psiReference) {
                    return processor.test(psiReference, collector);
                }
            };
        }
        else {
            this.processor = psiReference -> processor.test(psiReference, collector);
        }
    }

    public boolean runQuery() {
        return query.forEach(processor);
    }

    @Override
    public String toString() {
        return query + " -> " + collector;
    }
}
