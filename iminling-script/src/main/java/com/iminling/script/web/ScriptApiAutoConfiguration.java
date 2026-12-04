package com.iminling.script.web;

import com.iminling.script.autoconfigure.ScriptAutoConfiguration;
import com.iminling.script.engine.ScriptRuntime;
import com.iminling.web.internal.InternalCallProperties;
import com.iminling.web.notice.ErrorNotifier;

import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** 开启 app.script.api.enabled 时注册接口脚本过滤器；缺少脚本存储或 ApiCustomerResolver 时启动失败。 */
@AutoConfiguration(after = ScriptAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({InternalCallProperties.class, RequestMappingHandlerMapping.class})
@ConditionalOnProperty(prefix = "app.script.api", name = "enabled", havingValue = "true")
@EnableConfigurationProperties({ScriptApiProperties.class, InternalCallProperties.class})
public class ScriptApiAutoConfiguration {
    // 过滤器早于 MVC 创建，接口映射延迟到首次请求时获取
    @Bean
    @ConditionalOnMissingBean
    public ApiScriptFilter apiScriptFilter(
            ScriptRuntime runtime,
            ApiCustomerResolver customers,
            ScriptApiProperties properties,
            InternalCallProperties internal,
            ObjectProvider<ErrorNotifier> notifier,
            BeanFactory beans) {
        return new ApiScriptFilter(
                runtime,
                customers,
                new ApiMatcher(
                        () ->
                                beans.getBean(
                                        "requestMappingHandlerMapping",
                                        RequestMappingHandlerMapping.class)),
                properties,
                internal.getHeader(),
                (key, message) ->
                        notifier.ifAvailable(target -> target.notifyMessage(key, message)));
    }

    @Bean
    public SmartInitializingSingleton apiScriptPreloader(ScriptRuntime runtime) {
        return () -> runtime.preload(ApiScript.class);
    }
}
