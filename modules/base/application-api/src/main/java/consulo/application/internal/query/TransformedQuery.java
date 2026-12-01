package consulo.application.internal.query;

import consulo.application.util.query.Query;

/**
 * A query whose results are those of another query, transformed. A search engine which runs queries together may take
 * it apart into the query it is built on and the transformation, without knowing how it was made.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public interface TransformedQuery<B, R> extends Query<R> {
    Query<? extends B> getBaseQuery();

    XTransformation<? super B, ? extends R> getTransformation();
}
