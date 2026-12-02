package com.bjfu.lincao.common.datascope;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.springframework.stereotype.Component;

import com.bjfu.lincao.common.security.CurrentUser;
import com.bjfu.lincao.common.security.UnauthenticatedException;
import com.bjfu.lincao.common.security.UserContext;

/**
 * 把登录账号的组织子树注入到 SQL：`<别名><列> IN (SELECT org_id FROM core_org WHERE org_path LIKE '<path>%')`。
 *
 * 实现说明：
 * - 只对标注了 {@link DataScope} 的 Mapper 方法生效，未标注即白名单（字典表、platform_* 等）。
 * - orgPath 来自数据库、且用严格正则校验后再内联，避免注入。
 * - 插入位置为顶层 ORDER BY / LIMIT / GROUP BY / HAVING 之前；本项目 Mapper 的 SQL 均为单层查询，故取首个 WHERE。
 */
@Component
@Intercepts(@Signature(type = StatementHandler.class, method = "prepare",
        args = {java.sql.Connection.class, Integer.class}))
public class DataScopeInterceptor implements Interceptor {

    private static final Pattern ORG_PATH = Pattern.compile("^/[0-9]+(/[0-9]+)*/$");
    private static final String[] TAIL_KEYWORDS = {" ORDER BY ", " LIMIT ", " GROUP BY ", " HAVING "};

    private final Map<String, DataScope> cache = new ConcurrentHashMap<>();

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        StatementHandler handler = (StatementHandler) invocation.getTarget();
        MappedStatement ms = resolveMappedStatement(handler);
        DataScope ds = ms == null ? null : resolve(ms.getId());
        if (ds != null) {
            BoundSql boundSql = handler.getBoundSql();
            String rewritten = inject(boundSql.getSql(), ds);
            if (rewritten != null) {
                Field field = BoundSql.class.getDeclaredField("sql");
                field.setAccessible(true);
                field.set(boundSql, rewritten);
            }
        }
        return invocation.proceed();
    }

    /** RoutingStatementHandler 把目标语句放在 delegate 里；直接拿到映射语句的 id。 */
    private MappedStatement resolveMappedStatement(StatementHandler handler) {
        MetaObject meta = MetaObject.forObject(handler,
                SystemMetaObject.DEFAULT_OBJECT_FACTORY,
                SystemMetaObject.DEFAULT_OBJECT_WRAPPER_FACTORY,
                new org.apache.ibatis.reflection.DefaultReflectorFactory());
        for (String name : new String[]{"delegate.mappedStatement", "mappedStatement"}) {
            try {
                Object value = meta.getValue(name);
                if (value instanceof MappedStatement statement) {
                    return statement;
                }
            } catch (Exception ignored) {
                // 换下一个路径
            }
        }
        return null;
    }

    /** 从 MappedStatement id 反查注解；查不到返回 null（白名单）。 */
    private DataScope resolve(String statementId) {
        return cache.computeIfAbsent(statementId, id -> {
            int idx = id.lastIndexOf('.');
            if (idx < 0) {
                return null;
            }
            String className = id.substring(0, idx);
            String methodName = id.substring(idx + 1);
            try {
                Class<?> mapper = Class.forName(className);
                for (var method : mapper.getMethods()) {
                    if (method.getName().equals(methodName)) {
                        DataScope ds = method.getAnnotation(DataScope.class);
                        if (ds != null) {
                            return ds;
                        }
                    }
                }
                return null;
            } catch (ClassNotFoundException ex) {
                return null;
            }
        });
    }

    private String inject(String sql, DataScope ds) {
        CurrentUser user = UserContext.get();
        if (user == null) {
            throw new UnauthenticatedException("数据范围注入失败：当前无登录上下文");
        }
        String path = user.orgPath();
        if (path == null || !ORG_PATH.matcher(path).matches()) {
            throw new IllegalStateException("非法的 org_path：" + path);
        }

        String cond;
        if (ds.via().isEmpty()) {
            cond = ds.alias() + ds.column()
                    + " IN (SELECT org_id FROM core_org WHERE org_path LIKE '" + path + "%')";
        } else {
            cond = ds.alias() + ds.column()
                    + " IN (SELECT " + ds.viaKey() + " FROM " + ds.via()
                    + " WHERE org_id IN (SELECT org_id FROM core_org WHERE org_path LIKE '" + path + "%'))";
        }

        String upper = sql.toUpperCase();
        int insertAt = upper.length();
        for (String kw : TAIL_KEYWORDS) {
            int i = upper.indexOf(kw);
            if (i >= 0 && i < insertAt) {
                insertAt = i;
            }
        }
        String head = sql.substring(0, insertAt);
        String tail = sql.substring(insertAt);
        boolean hasWhere = head.toUpperCase().contains(" WHERE ");
        String glue = hasWhere ? " AND (" : " WHERE (";
        return head + glue + cond + ")" + tail;
    }
}
