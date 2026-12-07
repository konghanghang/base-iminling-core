package com.iminling.web.event;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** 异步事件线程池配置。 */
@Getter
@Setter
@ConfigurationProperties("app.event")
public class AsyncEventProperties {
    /** 线程池，键为名称；未配置 default 时使用默认值。 */
    private Map<String, Pool> pools = new LinkedHashMap<>();
    /** 应用关闭时等待已排队事件执行完的最长时间。 */
    private Duration shutdownTimeout = Duration.ofSeconds(30);

    @Getter
    @Setter
    public static class Pool {
        private int threads = 4;
        private int queue = 1000;
        private Overflow overflow = Overflow.DISCARD;
    }

    /** 队列满时的处理方式。 */
    public enum Overflow {
        /** 丢弃事件，记录错误日志并累计拒绝次数。 */
        DISCARD,
        /** 由发布事件的线程直接执行，不丢事件但会拖慢发布方。 */
        CALLER_RUNS
    }
}
