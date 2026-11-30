package consulo.language.impl.internal.model.search;

import consulo.application.util.query.Query;

// from kotlin
public interface DecomposableQuery<R> extends Query<R> {
    
    Requests<R> decompose();
}

