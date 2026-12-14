package consulo.endpoint.impl.internal.view;

import consulo.navigation.NavigateOptions;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.Navigatable;

public final class EndpointRowNavigatable implements Navigatable {
    private final EndpointView myView;
    private final EndpointRow<?, ?> myRow;

    public EndpointRowNavigatable(EndpointView view, EndpointRow<?, ?> row) {
        myView = view;
        myRow = row;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.uiNavigation(request -> {
            boolean requestFocus = request.requestFocus();
            myView.navigate(myRow, requestFocus);
        });
    }

    @Override
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.SOURCE;
    }

}
