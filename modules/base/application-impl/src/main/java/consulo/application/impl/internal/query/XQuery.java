package consulo.application.impl.internal.query;

import consulo.application.internal.query.TransformedQuery;
import consulo.application.internal.query.XResult;
import consulo.application.internal.query.XTransformation;
import consulo.application.util.query.AbstractQuery;
import consulo.application.util.query.Query;

import java.util.function.Predicate;

// from kotlin
public final class XQuery<B, R> extends AbstractQuery<R> implements TransformedQuery<B, R> {
    private Query<? extends B> baseQuery;

    private XTransformation<? super B, ? extends R> transformation;

    public XQuery(Query<? extends B> baseQuery, XTransformation<? super B, ? extends R> transformation) {
        super();
        this.baseQuery = baseQuery;
        this.transformation = transformation;
    }

    @Override
    protected boolean processResults(Predicate<? super R> consumer) {
        return baseQuery.forEach(baseValue -> {
            for (XResult<? extends R> result : transformation.apply(baseValue)) {
                if (!result.process(consumer)) {
                    return false;
                }
            }

            return true;
        });
    }

    @Override
    public Query<? extends B> getBaseQuery() {
        return baseQuery;
    }

    @Override
    public XTransformation<? super B, ? extends R> getTransformation() {
        return transformation;
    }
}
