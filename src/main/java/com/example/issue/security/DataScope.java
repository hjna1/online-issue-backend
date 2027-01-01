package com.example.issue.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 第二层数据权限标记：切面将当前用户的数据范围放入线程上下文，
 * DAO 通过 DataScopeSql 生成行级过滤条件。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DataScope {

    String value() default "i";
}
