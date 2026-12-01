package consulo.language.impl.internal.model.search;

import consulo.application.internal.query.TransformationUtil;
import consulo.application.internal.query.TransformedQuery;
import consulo.application.internal.query.XTransformation;
import consulo.language.impl.internal.psi.search.LeafOccurrence;
import consulo.application.util.query.Query;
import consulo.util.collection.ContainerUtil;

import java.util.List;

// from kotlin
public class RequestsUtil {
    
    @SuppressWarnings("unchecked")
    public static <T> Requests<T> decompose(Query<T> query) {
        if (query instanceof DecomposableQuery) {
            return ((DecomposableQuery<T>) query).decompose();
        }
        if (query instanceof TransformedQuery) {
            return decomposeTransformed((TransformedQuery<?, T>) query);
        }
        return new Requests<>(List.of(), List.of(new QueryRequest<>(query, TransformationUtil.<T>idTransform())), List.of());
    }

    @SuppressWarnings("unchecked")
    private static <B, T> Requests<T> decomposeTransformed(TransformedQuery<B, T> query) {
        return (Requests<T>) andThen(decompose((Query<B>) query.getBaseQuery()), query.getTransformation());
    }

    
    public static <B, R> Requests<R> andThen(
        Requests<? extends B> thisRequest,
        XTransformation<? super B, ? extends R> transformation
    ) {
        List<ParametersRequest<?, ? extends R>> params =
            ContainerUtil.map(thisRequest.getParametersRequests(), it -> RequestsUtil.andThen(it, transformation));
        List<QueryRequest<?, ? extends R>> queries =
            ContainerUtil.map(thisRequest.getQueryRequests(), it -> RequestsUtil.andThen(it, transformation));
        List<WordRequest<? extends R>> wordRequests =
            ContainerUtil.map(thisRequest.getWordRequests(), it -> RequestsUtil.andThen(it, transformation));
        return new Requests<>(params, queries, wordRequests);
    }

    
    public static <B, R> WordRequest<R> andThen(
        WordRequest<? extends B> thisWordRequest,
        XTransformation<? super B, ? extends R> t
    ) {
        return new WordRequest<>(
            thisWordRequest.getSearchWordRequest(),
            thisWordRequest.getInjectionInfo(),
            TransformationUtil.<LeafOccurrence, B, R>karasique(thisWordRequest.getTransformation(), t)
        );
    }

    
    public static <B, R, I> QueryRequest<B, R> andThen(
        QueryRequest<B, ? extends I> thisQuery,
        XTransformation<? super I, ? extends R> t
    ) {
        return new QueryRequest<>(thisQuery.getQuery(), TransformationUtil.<B, I, R>karasique(thisQuery.getTransformation(), t));
    }

    
    public static <B, R, I> ParametersRequest<B, R> andThen(
        ParametersRequest<B, ? extends I> thisParameters,
        XTransformation<? super I, ? extends R> t
    ) {
        return new ParametersRequest<>(
            thisParameters.getParams(),
            TransformationUtil.<B, I, R>karasique(thisParameters.getTransformation(), t)
        );
    }
}
