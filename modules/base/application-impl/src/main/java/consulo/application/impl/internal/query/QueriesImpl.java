package consulo.application.impl.internal.query;

import consulo.application.internal.query.TransformationUtil;
import consulo.application.internal.query.XTransformation;
import consulo.annotation.component.ServiceImpl;
import consulo.application.util.query.Queries;
import consulo.application.util.query.Query;
import consulo.util.collection.ContainerUtil;
import jakarta.inject.Singleton;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

// from kotlin
@Singleton
@ServiceImpl
public final class QueriesImpl extends Queries {
  
  @Override
  protected <I, O> Query<O> transforming(Query<? extends I> base, Function<? super I, ? extends Collection<? extends O>> transformation) {
    return new XQuery<I, O>(base, TransformationUtil.<I, O>xValueTransform(transformation::apply));
  }

  
  @Override
  protected <I, O> Query<O> flatMapping(Query<? extends I> base, Function<? super I, ? extends Query<? extends O>> mapper) {
    return new XQuery<I, O>(base, xQueryTransform((baseValue) -> List.of(mapper.apply(baseValue))));
  }

  private static <B, R> XTransformation<? super B, ? extends R> xQueryTransform(Function<? super B, ? extends Collection<Query<? extends R>>> subQueries) {
    return (baseValue) -> ContainerUtil.map(subQueries.apply(baseValue), QueryResult::new);
  }
}

