package com.iminling.web.audit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.iminling.web.exception.BizException;
import com.iminling.web.log.ClientInfo;
import com.iminling.web.util.ThreadContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

class AuditTest {
    record User(String name, String password) {}

    static class UserService {
        @Audit(module = "用户", action = "新增", target = "#result", fields = "#user.name()")
        public Long create(User user) {
            AuditDetails.put("before", null);
            AuditDetails.put("after", Map.of("level", 2));
            return 42L;
        }

        @Audit(action = "删除", target = "#id", fields = "#result.name()")
        public User delete(long id, RuntimeException error) {
            throw error;
        }

        @Audit(action = "事务")
        @Transactional
        public void transactional() {}
    }

    private final List<AuditRecord> records = new ArrayList<>();
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withConfiguration(
                            AutoConfigurations.of(
                                    AopAutoConfiguration.class, AuditAutoConfiguration.class))
                    .withBean(UserService.class);

    @AfterEach
    void clear() {
        ThreadContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void recordsOnlyDeclaredFieldsWithOperatorAndIp() {
        ClientInfo client = new ClientInfo();
        client.setRequestIp("10.0.0.1");
        ThreadContext.setClientInfo(client);
        ThreadContext.setAccount("u1");
        var request = new MockHttpServletRequest("POST", "/users");
        request.setQueryString("phone=13800000000");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        runner.withBean(AuditRecorder.class, () -> records::add)
                .withBean(
                        AuditOperatorProvider.class,
                        () -> () -> new AuditOperator(ThreadContext.getAccount(String.class), "张三"))
                .run(
                        context -> {
                            context.getBean(UserService.class).create(new User("李四", "secret"));
                            AuditRecord record = records.get(0);
                            assertEquals("42", record.target());
                            assertEquals(new AuditOperator("u1", "张三"), record.operator());
                            assertEquals("10.0.0.1", record.ip());
                            assertEquals("/users", record.uri());
                            assertEquals("POST", record.httpMethod());
                            assertTrue(record.success());
                            assertEquals("李四", record.details().get("user.name()"));
                            assertEquals("{\"level\":2}", record.details().get("after"));
                            assertFalse(record.toString().contains("secret"));
                        });
    }

    @Test
    void recordsFailureAndRethrowsWithoutLeakingMessage() {
        runner.withBean(AuditRecorder.class, () -> records::add)
                .run(
                        context -> {
                            var service = context.getBean(UserService.class);
                            var biz = new BizException("不能删除自己");
                            var sql = new IllegalStateException("Duplicate entry '13800000000'");
                            assertSame(
                                    biz,
                                    assertThrows(
                                            BizException.class, () -> service.delete(7, biz)));
                            assertSame(
                                    sql,
                                    assertThrows(
                                            IllegalStateException.class,
                                            () -> service.delete(7, sql)));
                            assertFalse(records.get(0).success());
                            assertEquals("7", records.get(0).target());
                            assertEquals("不能删除自己", records.get(0).error());
                            assertEquals(
                                    IllegalStateException.class.getName(), records.get(1).error());
                            assertNull(records.get(0).uri());
                        });
    }

    @Test
    void recorderFailureAffectsNeitherBusinessNorOtherRecorders() {
        runner.withBean(
                        "broken",
                        AuditRecorder.class,
                        () ->
                                record -> {
                                    throw new Exception("down");
                                })
                .withBean("working", AuditRecorder.class, () -> records::add)
                .run(
                        context -> {
                            var service = context.getBean(UserService.class);
                            assertEquals(42L, service.create(new User("a", "b")));
                            assertEquals(1, records.size());
                        });
    }

    @Test
    void recordsAfterCommit() {
        List<String> events = new ArrayList<>();
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        doAnswer(invocation -> events.add("commit")).when(transactions).commit(any());
        runner.withUserConfiguration(TxConfig.class)
                .withBean(PlatformTransactionManager.class, () -> transactions)
                .withBean(AuditRecorder.class, () -> record -> events.add("audit"))
                .run(
                        context -> {
                            context.getBean(UserService.class).transactional();
                            assertEquals(List.of("commit", "audit"), events);
                        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TxConfig {}

    @Test
    void logsByDefault() {
        runner.run(
                context -> {
                    assertNotNull(context.getBean(LogAuditRecorder.class));
                    assertEquals(
                            42L, context.getBean(UserService.class).create(new User("a", "b")));
                });
    }
}
