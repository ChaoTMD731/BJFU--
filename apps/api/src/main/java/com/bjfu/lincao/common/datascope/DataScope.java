package com.bjfu.lincao.common.datascope;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 组织数据范围注入。标注在 Mapper 方法上，由 {@link DataScopeInterceptor} 在执行前
 * 向 SQL 追加"按登录账号的组织子树过滤"的条件。
 *
 * 用法一（表自身有 org_id）：
 * <pre>@DataScope(column = "org_id")</pre>
 * 用法二（表只有 region_id，需要经 core_region 反查 org）：
 * <pre>@DataScope(column = "region_id", via = "core_region", viaKey = "region_id")</pre>
 *
 * 白名单：未标注的 Mapper 方法不注入（字典表、sys_*、platform_* 属于白名单，
 * 见 AGENTS.md §3 规则 8）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DataScope {

    /** SQL 中该列的限定前缀，含点，例如 "r." ；无别名时留空。 */
    String alias() default "";

    /** 参与过滤的列名：直接是 org_id，或用于反查的区域键（见 via）。 */
    String column() default "org_id";

    /** 反查表：为空表示 column 本身就是 org_id。 */
    String via() default "";

    /** 反查表中与 column 对应的键列。 */
    String viaKey() default "";
}
