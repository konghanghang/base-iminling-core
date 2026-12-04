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
    void disabledWithoutRedissonClient() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LockAutoConfiguration.class))
                .run(context -> assertTrue(context.getBeansOfType(LockClient.class).isEmpty()));
    }
}
