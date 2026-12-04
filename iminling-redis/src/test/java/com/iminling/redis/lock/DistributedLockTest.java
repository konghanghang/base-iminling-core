package com.iminling.redis.lock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

class DistributedLockTest {
    record Order(long id) {}

    static class OrderService {
        private final AtomicInteger calls = new AtomicInteger();

        public int calls() {
            return calls.get();
        }

        @DistributedLock(name = "order", key = "#order.id()")
        public String pay(Order order) {
            calls.incrementAndGet();
            return "paid-" + order.id();
        }

        @DistributedLock(waitTime = 2, leaseTime = 30, timeUnit = TimeUnit.SECONDS)
        public void sync() {
            calls.incrementAndGet();
        }

        @DistributedLock(name = "order", key = "#order")
        public void nullKey(Order order) {
            calls.incrementAndGet();
        }
    }

    private final RedissonClient redisson = mock(RedissonClient.class);
    private final RLock lock = mock(RLock.class);

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withConfiguration(
                            AutoConfigurations.of(
                                    AopAutoConfiguration.class, LockAutoConfiguration.class))
                    .withBean(RedissonClient.class, () -> redisson)
                    .withBean(OrderService.class);

    @BeforeEach
    void setUp() {
        when(redisson.getLock(anyString())).thenReturn(lock);
    }

    @Test
    void locksWithSpelKeyAndReleasesHeldLock() throws Exception {
        when(lock.tryLock(0, -1, TimeUnit.MILLISECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        runner.run(
                context -> {
                    var service = context.getBean(OrderService.class);
                    assertEquals("paid-42", service.pay(new Order(42)));
                    verify(redisson).getLock("lock:order:42");
                    verify(lock).unlock();
                });
    }

    @Test
    void usesMethodNameAndAnnotatedTimes() throws Exception {
        when(lock.tryLock(2, 30, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(false);
        runner.run(
                context -> {
                    context.getBean(OrderService.class).sync();
                    verify(redisson).getLock("lock:" + OrderService.class.getName() + ".sync");
                    verify(lock, never()).unlock();
                });
    }

    @Test
    void failsWithoutRunningMethodWhenLockIsBusy() throws Exception {
        when(lock.tryLock(anyLong(), anyLong(), any())).thenReturn(false);
        runner.run(
                context -> {
                    var service = context.getBean(OrderService.class);
                    var error =
                            assertThrows(LockAcquireException.class, () -> service.pay(new Order(1)));
                    assertEquals("lock:order:1", error.getKey());
                    assertEquals(0, service.calls());
                    verify(lock, never()).unlock();
                });
    }

    @Test
    void customFailureHandlerDecidesResult() throws Exception {
        when(lock.tryLock(anyLong(), anyLong(), any())).thenReturn(false);
        runner.withBean(LockFailureHandler.class, () -> (key, invocation) -> "busy:" + key)
                .run(
                        context ->
                                assertEquals(
                                        "busy:lock:order:7",
                                        context.getBean(OrderService.class).pay(new Order(7))));
    }

    @Test
    void rejectsNullKey() {
        runner.run(
                context -> {
                    var service = context.getBean(OrderService.class);
                    assertThrows(IllegalStateException.class, () -> service.nullKey(null));
                    assertEquals(0, service.calls());
                });
    }

    @Test
    void unlockFailureDoesNotChangeMethodResult() throws Exception {
        when(lock.tryLock(anyLong(), anyLong(), any())).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        doThrow(new IllegalMonitorStateException("expired")).when(lock).unlock();
        runner.run(
                context ->
                        assertEquals(
                                "paid-3", context.getBean(OrderService.class).pay(new Order(3))));
    }

    static class TxService {
        @DistributedLock(name = "tx")
        @Transactional
        public void run() {}
    }

    @Test
    void lockWrapsTransaction() throws Exception {
        List<String> events = new ArrayList<>();
        when(lock.tryLock(anyLong(), anyLong(), any()))
                .thenAnswer(invocation -> events.add("lock"));
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        doAnswer(invocation -> events.add("unlock")).when(lock).unlock();
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any()))
                .thenAnswer(
                        invocation -> {
                            events.add("begin");
                            return new SimpleTransactionStatus();
                        });
        doAnswer(invocation -> events.add("commit")).when(transactions).commit(any());
        runner.withUserConfiguration(TxConfig.class)
                .withBean(PlatformTransactionManager.class, () -> transactions)
                .withBean(TxService.class)
                .run(
                        context -> {
                            context.getBean(TxService.class).run();
                            assertEquals(List.of("lock", "begin", "commit", "unlock"), events);
                        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TxConfig {}

    @Test
    void disabledWithoutRedissonClient() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LockAutoConfiguration.class))
                .run(context -> assertTrue(context.getBeansOfType(LockClient.class).isEmpty()));
    }
}
