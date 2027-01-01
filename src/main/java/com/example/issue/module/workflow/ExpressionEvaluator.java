package com.example.issue.module.workflow;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 受限条件表达式求值器：仅支持 field == 'value' / field != 'value'， fail-closed。
 * 不允许任意脚本执行，防止流程配置引入代码注入风险。
 */
@Component
public class ExpressionEvaluator {

    private static final Pattern EXPRESSION = Pattern.compile("^([A-Za-z0-9_]+)\\s*(==|!=)\\s*'([^']*)'$");

    public boolean matches(String expression, Map<String, ?> fieldValues) {
        if (expression == null || expression.isBlank()) {
            return true;
        }
        Matcher matcher = EXPRESSION.matcher(expression.trim());
        if (!matcher.matches()) {
            return false;
        }
        Object actual = fieldValues.get(matcher.group(1));
        String expected = matcher.group(3);
        boolean equal = expected.equals(actual == null ? "" : String.valueOf(actual));
        return "==".equals(matcher.group(2)) ? equal : !equal;
    }
}
