package com.iminling.core.config.mybatis;

import com.iminling.core.notice.ErrorNotifier;

import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.*;
import org.apache.ibatis.plugin.*;
import org.apache.ibatis.session.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.function.Supplier;

/** 执行耗时超过阈值的 SQL 输出 WARN 日志，可选发送通知；不记录参数。 */
@Intercepts({
    @Signature(
            type = Executor.class,
            method = "update",
            args = {MappedStatement.class, Object.class}),
    @Signature(
            type = Executor.class,
            method = "query",
            args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
    @Signature(
            type = Executor.class,
            method = "query",
            args = {
                MappedStatement.class,
                Object.class,
                RowBounds.class,
                ResultHandler.class,
                CacheKey.class,
                BoundSql.class
            })
})
public class SlowSqlInterceptor implements Interceptor {
    private static final Logger LOG = LoggerFactory.getLogger(SlowSqlInterceptor.class);
    private final long thresholdNanos;
    private final Supplier<ErrorNotifier> notifier;

    /**
     * @param notifier 首次出现慢 SQL 时才获取，返回 null 时只记录日志
     */
    public SlowSqlInterceptor(Duration threshold, Supplier<ErrorNotifier> notifier) {
        this.thresholdNanos = threshold.toNanos();
        this.notifier = notifier;
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        long start = System.nanoTime();
        try {
            return invocation.proceed();
        } finally {
            long elapsed = System.nanoTime() - start;
            if (elapsed >= thresholdNanos) report(invocation, elapsed / 1_000_000);
        }
    }

    private void report(Invocation invocation, long millis) {
        MappedStatement statement = (MappedStatement) invocation.getArgs()[0];
        BoundSql sql =
                invocation.getArgs().length == 6
                        ? (BoundSql) invocation.getArgs()[5]
                        : statement.getBoundSql(invocation.getArgs()[1]);
        String text = sql.getSql().replaceAll("\\s+", " ");
        LOG.warn("慢SQL, 方法:{}, 耗时:{}毫秒, SQL:{}", statement.getId(), millis, text);
        ErrorNotifier current = notifier.get();
        if (current == null) return;
        try {
            current.notifyMessage(
                    "slow-sql:" + statement.getId(),
                    "慢SQL " + statement.getId() + " 耗时 " + millis + " 毫秒\n" + text);
        } catch (RuntimeException error) {
            LOG.warn("Failed to send slow SQL notice, statement:{}", statement.getId(), error);
        }
    }
}
