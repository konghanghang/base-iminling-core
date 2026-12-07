package com.iminling.rocketmq;

/** 消费方式。 */
public enum ConsumeMode {
    /** 同组实例分摊消费，失败后由 RocketMQ 重试。 */
    CLUSTERING,
    /** 每个实例都消费一遍，失败不重试。 */
    BROADCASTING,
    /** 同组分摊，同一队列按顺序逐条消费；失败时暂停该队列后重试。 */
    ORDERLY
}
