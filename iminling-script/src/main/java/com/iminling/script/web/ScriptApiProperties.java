package com.iminling.script.web;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/** 对外接口按客户定制的配置。 */
@Getter
@Setter
@ConfigurationProperties("app.script.api")
public class ScriptApiProperties {
    private boolean enabled;
    /** 传递 appKey 的查询参数；与请求头同时出现且不一致时不执行脚本。 */
    private String appKeyParam = "appKey";
    /** 传递 appKey 的请求头。 */
    private String appKeyHeader = "appKey";
    /** 交给脚本处理的请求体上限，超过时返回 413。 */
    private DataSize maxBodySize = DataSize.ofMegabytes(2);
    /** 过滤器顺序，业务验签过滤器必须排在其后。 */
    private int order;
    /** 脚本失败时是否发送错误通知，开关、接收人和抑制规则与其他错误通知相同。 */
    private boolean notice;
}
