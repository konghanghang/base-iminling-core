package com.iminling.core.notice;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** 错误通知配置；接收人与总开关沿用 error.notice.user 与 errorHandler.enable。 */
@Getter
@Setter
@ConfigurationProperties("app.notice")
public class NoticeProperties {
    /** 相同异常的通知抑制窗口，0 表示不抑制。 */
    private Duration suppressWindow = Duration.ZERO;
}
