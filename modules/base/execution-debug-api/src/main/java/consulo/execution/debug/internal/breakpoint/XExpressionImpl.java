/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.execution.debug.internal.breakpoint;

import consulo.execution.debug.breakpoint.XExpression;
import consulo.execution.debug.evaluation.EvaluationMode;
import consulo.language.Language;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * @author egor
 */
public class XExpressionImpl implements XExpression {
    private final String myExpression;
    private final String myLanguageId;
    private final String myCustomInfo;
    private final EvaluationMode myMode;

    public XExpressionImpl(String expression, String languageId, String customInfo) {
        this(expression, languageId, customInfo, EvaluationMode.EXPRESSION);
    }

    public XExpressionImpl(String expression, String languageId, String customInfo, EvaluationMode mode) {
        myExpression = expression;
        myLanguageId = languageId;
        myCustomInfo = customInfo;
        myMode = mode;
    }

    @Override
    public String getExpression() {
        return myExpression;
    }

    @Override
    public String getLanguageId() {
        return myLanguageId;
    }

    @Override
    public String getCustomInfo() {
        return myCustomInfo;
    }

    @Override
    public EvaluationMode getMode() {
        return myMode;
    }

    public static XExpressionImpl changeLanguage(XExpression expression, @Nullable Language language) {
        return new XExpressionImpl(
            expression.getExpression(),
            language == null ? null : language.getID(),
            expression.getCustomInfo(),
            expression.getMode()
        );
    }

    public static XExpressionImpl changeText(XExpression expression, String newExpression) {
        return new XExpressionImpl(newExpression, expression.getLanguageId(), expression.getCustomInfo(), expression.getMode());
    }

    @Override
    public String toString() {
        return myExpression;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        XExpressionImpl that = (XExpressionImpl) o;

        return Objects.equals(myCustomInfo, that.myCustomInfo)
            && myExpression.equals(that.myExpression)
            && Objects.equals(myLanguageId, that.myLanguageId)
            && myMode == that.myMode;
    }

    @Override
    public int hashCode() {
        int result = myExpression.hashCode();
        result = 31 * result + Objects.hashCode(myLanguageId);
        result = 31 * result + Objects.hashCode(myCustomInfo);
        result = 31 * result + Objects.hashCode(myMode);
        return result;
    }
}
