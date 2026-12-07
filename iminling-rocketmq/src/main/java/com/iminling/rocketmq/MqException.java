package com.iminling.rocketmq;

/** 消息发送失败。 */
public class MqException extends RuntimeException {
    public MqException(String message, Throwable cause) {
        super(message, cause);
    }
}
