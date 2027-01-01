package com.example.issue.security;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataScopeSqlTest {

    @Test
    void shouldBuildSelfScope() {
        AuthUser user = new AuthUser(7, "u", "U", 1L, Set.of("MEMBER"),
                Set.of("issue:view"), "SELF", List.of(), List.of());
        DataScopeSql.ScopeCondition condition = DataScopeSql.forIssue(user, "i");
        assertTrue(condition.sql().contains("i.creator_id = ?"));
        assertEquals(3, condition.params().size());
    }

    @Test
    void shouldBuildAllScope() {
        AuthUser user = new AuthUser(1, "admin", "A", 1L, Set.of("ADMIN"),
                Set.of("issue:view"), "ALL", List.of(), List.of());
        assertEquals("1 = 1", DataScopeSql.forIssue(user, "i").sql());
    }

    @Test
    void shouldDenyWhenNoUser() {
        assertEquals("1 = 0", DataScopeSql.forIssue(null, "i").sql());
    }

    @Test
    void shouldBuildDeptOnlyScope() {
        AuthUser user = user("DEPT_ONLY", 3L, List.of(), List.of());
        DataScopeSql.ScopeCondition condition = DataScopeSql.forIssue(user, "i");
        assertEquals("i.creator_dept_id = ?", condition.sql());
        assertEquals(List.of(3L), condition.params());
    }

    @Test
    void shouldBuildDeptAndChildScope() {
        AuthUser user = user("DEPT_AND_CHILD", 3L, List.of(), List.of());
        DataScopeSql.ScopeCondition condition = DataScopeSql.forIssue(user, "i");
        assertTrue(condition.sql().contains("sys_dept"));
        assertEquals(2, condition.params().size());
    }

    @Test
    void shouldDenyDeptAndChildWhenDeptMissing() {
        AuthUser user = user("DEPT_AND_CHILD", null, List.of(), List.of());
        assertEquals("1 = 0", DataScopeSql.forIssue(user, "i").sql());
    }

    @Test
    void shouldBuildCustomScopeWithDeptAndProduct() {
        AuthUser user = user("CUSTOM", 1L, List.of("10", "11"), List.of("PRODUCT_A"));
        DataScopeSql.ScopeCondition condition = DataScopeSql.forIssue(user, "i");
        assertTrue(condition.sql().contains("i.creator_dept_id IN (?,?)"));
        assertTrue(condition.sql().contains("OR i.product_code IN (?)"));
        assertEquals(List.of("10", "11", "PRODUCT_A"), condition.params());
    }

    @Test
    void shouldBuildCustomScopeWithProductOnly() {
        AuthUser user = user("CUSTOM", 1L, List.of(), List.of("PRODUCT_B"));
        DataScopeSql.ScopeCondition condition = DataScopeSql.forIssue(user, "i");
        assertTrue(condition.sql().contains("1 = 0"));
        assertTrue(condition.sql().contains("i.product_code IN (?)"));
        assertEquals(List.of("PRODUCT_B"), condition.params());
    }

    @Test
    void shouldDenyCustomScopeWithoutAnyReference() {
        AuthUser user = user("CUSTOM", 1L, List.of(), List.of());
        assertEquals("1 = 0", DataScopeSql.forIssue(user, "i").sql());
    }

    @Test
    void shouldFallbackToSelfForUnknownScope() {
        AuthUser user = user("SOMETHING_ELSE", 1L, List.of(), List.of());
        assertTrue(DataScopeSql.forIssue(user, "i").sql().contains("i.creator_id = ?"));
    }

    private AuthUser user(String scope, Long deptId, List<String> deptIds, List<String> products) {
        return new AuthUser(7, "u", "U", deptId, Set.of("MEMBER"), Set.of("issue:view"), scope, deptIds, products);
    }
}
