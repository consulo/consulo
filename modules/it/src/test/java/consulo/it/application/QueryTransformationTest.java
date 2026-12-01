/*
 * Copyright 2013-2026 consulo.io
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
package consulo.it.application;

import consulo.application.internal.query.TransformationUtil;
import consulo.application.internal.query.XResult;
import consulo.application.internal.query.XTransformation;
import consulo.application.util.query.CollectionQuery;
import consulo.application.util.query.Query;
import consulo.it.HeadlessApplicationExtension;
import consulo.language.impl.internal.model.search.QueryRequest;
import consulo.language.impl.internal.model.search.Requests;
import consulo.language.impl.internal.model.search.RequestsUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The transformations of a query work without the IDE modules, and a search engine taking a transformed query apart
 * still applies the transformations to what the base query finds.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class QueryTransformationTest {
    @Test
    public void mappingFilteringAndFlatMapping() {
        Query<Integer> base = new CollectionQuery<>(List.of(1, 2, 3));

        assertThat(base.mapping(value -> value * 10).findAll()).containsExactlyInAnyOrder(10, 20, 30);
        assertThat(base.filtering(value -> value % 2 == 1).findAll()).containsExactlyInAnyOrder(1, 3);
        assertThat(base.flatMapping(value -> new CollectionQuery<>(List.of(value, -value))).findAll())
            .containsExactlyInAnyOrder(1, -1, 2, -2, 3, -3);
    }

    @Test
    public void aMappedQueryDecomposesIntoItsBaseAndTheMappings() {
        Query<Integer> base = new CollectionQuery<>(List.of(1, 2));

        Requests<String> requests = RequestsUtil.decompose(base.mapping(value -> "v" + value).mapping(text -> text + "!"));

        Collection<? extends QueryRequest<?, ? extends String>> queryRequests = requests.getQueryRequests();
        assertThat(queryRequests).hasSize(1);
        assertThat(requests.getWordRequests()).isEmpty();
        assertThat(requests.getParametersRequests()).isEmpty();

        QueryRequest<?, ? extends String> request = queryRequests.iterator().next();
        assertThat(request.getQuery()).isSameAs(base);
        assertThat(apply(request.getTransformation(), List.of(1, 2))).containsExactly("v1!", "v2!");
    }

    @Test
    public void composingAppliesTheSecondStepToTheValuesOfTheFirst() {
        XTransformation<? super Integer, ? extends Integer> twice = TransformationUtil.xValueTransform(value -> List.of(value, value));
        XTransformation<? super Integer, ? extends String> text = TransformationUtil.xValueTransform(value -> List.of("#" + value));

        XTransformation<? super Integer, ? extends String> composed = TransformationUtil.karasique(twice, text);

        assertThat(apply(composed, List.of(3))).containsExactly("#3", "#3");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<Object> apply(XTransformation transformation, List<?> values) {
        List<Object> results = new ArrayList<>();
        for (Object value : values) {
            for (XResult<?> result : (Collection<XResult<?>>) transformation.apply(value)) {
                ((XResult) result).process(results::add);
            }
        }
        return results;
    }
}
