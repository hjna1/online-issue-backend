package com.example.issue.module.workflow;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpressionEvaluatorTest {

    private final ExpressionEvaluator evaluator = new ExpressionEvaluator();

    @Test
    void shouldMatchEquality() {
        assertTrue(evaluator.matches("sync_result == 'ACCEPTED'", Map.of("sync_result", "ACCEPTED")));
        assertFalse(evaluator.matches("sync_result == 'ACCEPTED'", Map.of("sync_result", "OBJECTION")));
    }

    @Test
    void shouldMatchInequality() {
        assertTrue(evaluator.matches("sync_result != 'ACCEPTED'", Map.of("sync_result", "OBJECTION")));
    }

    @Test
    void shouldFailClosedOnUnsupportedExpression() {
        assertFalse(evaluator.matches("System.exit(0)", Map.of()));
        assertTrue(evaluator.matches(null, Map.of()));
    }
}
