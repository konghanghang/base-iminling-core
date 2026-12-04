package com.iminling.script.engine;

import java.time.Duration;

/** 覆盖扩展点注解中的运行参数，未设置的项沿用注解值。 */
public final class PointOptions {
    private Duration timeout;
    private Integer maxConcurrency;
    private Integer queueCapacity;
    private double maxShare = 0.5;

    public PointOptions timeout(Duration timeout) {
        if (timeout != null && (timeout.isNegative() || timeout.isZero()))
            throw new IllegalArgumentException("扩展点超时必须大于 0");
        this.timeout = timeout;
        return this;
    }

    public PointOptions maxConcurrency(Integer maxConcurrency) {
        if (maxConcurrency != null && maxConcurrency < 1)
            throw new IllegalArgumentException("扩展点线程数必须大于 0");
        this.maxConcurrency = maxConcurrency;
        return this;
    }

    public PointOptions queueCapacity(Integer queueCapacity) {
        if (queueCapacity != null && queueCapacity < 0)
            throw new IllegalArgumentException("扩展点队列长度不能小于 0");
        this.queueCapacity = queueCapacity;
        return this;
    }

    /** 单个隔离维度值可占用的线程比例，1 表示不限制；只对声明了 isolateBy 的扩展点生效。 */
    public PointOptions maxShare(double maxShare) {
        if (!(maxShare > 0 && maxShare <= 1))
            throw new IllegalArgumentException("占用比例必须大于 0 且不超过 1");
        this.maxShare = maxShare;
        return this;
    }

    Duration getTimeout() {
        return timeout;
    }

    Integer getMaxConcurrency() {
        return maxConcurrency;
    }

    Integer getQueueCapacity() {
        return queueCapacity;
    }

    double getMaxShare() {
        return maxShare;
    }
}
