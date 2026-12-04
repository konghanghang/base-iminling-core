package com.iminling.core.config.mybatis;

import static org.junit.jupiter.api.Assertions.*;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.iminling.core.notice.ErrorNotifier;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

class SlowSqlInterceptorTest {
    public interface PingMapper {
        @Select("select 1")
        int ping();
    }

    private static SqlSessionFactory factory(SlowSqlInterceptor interceptor) {
        var configuration = new MybatisConfiguration();
        configuration.setEnvironment(
                new Environment(
                        "test",
                        new JdbcTransactionFactory(),
                        new DriverManagerDataSource("jdbc:h2:mem:slow;DB_CLOSE_DELAY=-1", "sa", "")));
        configuration.addMapper(PingMapper.class);
        configuration.addInterceptor(interceptor);
        return new MybatisSqlSessionFactoryBuilder().build(configuration);
    }

    private static List<String> run(Duration threshold) {
        List<String> sent = new ArrayList<>();
        var environment =
                new MockEnvironment()
                        .withProperty("errorHandler.enable", "true")
                        .withProperty("error.notice.user", "u1");
        var notifier =
                new ErrorNotifier(
                        environment,
                        List.of((user, content) -> sent.add(content)),
                        Throwable::toString,
                        Duration.ZERO);
        try (var session = factory(new SlowSqlInterceptor(threshold, () -> notifier)).openSession()) {
            assertEquals(1, session.getMapper(PingMapper.class).ping());
        }
        return sent;
    }

    @Test
    void notifiesStatementsAtOrAboveThreshold() {
        List<String> sent = run(Duration.ZERO);
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).startsWith("慢SQL " + PingMapper.class.getName() + ".ping"));
        assertTrue(sent.get(0).endsWith("select 1"));
    }

    @Test
    void ignoresFastStatements() {
        assertTrue(run(Duration.ofMinutes(1)).isEmpty());
    }
}
