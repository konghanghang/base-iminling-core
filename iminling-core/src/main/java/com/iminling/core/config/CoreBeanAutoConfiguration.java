package com.iminling.core.config;

import com.iminling.common.http.OkHttpUtils;
import com.iminling.common.json.JsonUtil;
import com.iminling.core.ApplicationConstant;
import com.iminling.core.config.argument.*;
import com.iminling.core.config.exception.*;
import com.iminling.core.config.filter.*;
import com.iminling.core.config.rest.*;
import com.iminling.core.config.value.GlobalReturnValueHandler;
import com.iminling.core.context.ContextPropagationInterceptor;
import com.iminling.core.log.RequestLogPolicy;
import com.iminling.core.log.RequestLogProperties;
import com.iminling.core.notice.ErrorNotifier;
import com.iminling.core.notice.NoticeProperties;
import com.iminling.core.notice.SendNoticeService;
import com.iminling.core.notice.StackTraceProperties;
import com.iminling.core.util.PathMatcher;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.RestTemplate;

import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@AutoConfiguration(
        beforeName = "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Import(GlobalSpringErrorHandlerConfig.class)
@EnableConfigurationProperties({
    RequestLogProperties.class,
    InterceptorProperties.class,
    HttpTimeoutProperties.class,
    StackTraceProperties.class,
    NoticeProperties.class,
    ErrorProperties.class
})
public class CoreBeanAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    public com.iminling.core.validation.ValidationInterceptor validationInterceptor() {
        return new com.iminling.core.validation.ValidationInterceptor();
    }

    @Bean
    @ConditionalOnMissingBean
    public CustomizeGlobalFilter customizeGlobalFilter(
            RequestLogProperties properties, ErrorProperties errors) {
        var debug = errors.getDebug();
        List<String> masks = debug.isEnabled() ? List.of(debug.getHeader()) : List.of();
        return new CustomizeGlobalFilter(new RequestLogPolicy(properties, masks));
    }

    @Bean
    @ConditionalOnMissingBean
    public ErrorNotifier errorNotifier(
            ConfigurableEnvironment environment,
            ObjectProvider<SendNoticeService> services,
            StackTraceProperties stackTrace,
            NoticeProperties notice) {
        return new ErrorNotifier(
                environment,
                services.orderedStream().toList(),
                stackTrace.renderer(),
                notice.getSuppressWindow());
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler(
            ErrorNotifier notifier, ErrorProperties properties, StackTraceProperties stackTrace) {
        return new GlobalExceptionHandler(notifier, properties, stackTrace.renderer());
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalReturnValueHandler globalReturnValueHandler() {
        return new GlobalReturnValueHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public JsonMapper objectMapper() {
        return JsonUtil.getInstant();
    }

    @Bean
    @ConditionalOnMissingBean
    public DefaultRequestDataReader defaultRequestDataReader(JsonMapper mapper) {
        return new DefaultRequestDataReader(mapper);
    }

    @Bean
    @ConditionalOnMissingBean({
        GlobalArgumentResolverConfig.class,
        GlobalArgumentBeanPostProcessor.class
    })
    public static GlobalArgumentBeanPostProcessor globalArgumentBeanPostProcessor(
            org.springframework.beans.factory.ObjectProvider<JsonMapper> mappers) {
        return new GlobalArgumentBeanPostProcessor(mappers::getObject);
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalInterceptor globalInterceptor(
            ConfigurableEnvironment environment,
            InterceptorProperties properties,
            DefaultRequestDataReader reader,
            List<LoginFilter> loginFilters,
            List<AuthFilter> authFilters) {
        List<com.iminling.core.config.filter.Filter> filters = new ArrayList<>();
        if ("enable"
                .equals(environment.getProperty(ApplicationConstant.KEY_FILTER_LOGIN, "enable")))
            filters.addAll(loginFilters);
        if ("enable".equals(environment.getProperty(ApplicationConstant.KEY_FILTER_AUTH, "enable")))
            filters.addAll(authFilters);
        var excludes =
                new PathMatcher(
                        Set.copyOf(properties.getExcludePaths()),
                        Set.copyOf(properties.getExcludeSuffixes()));
        return new GlobalInterceptor(reader, filters, excludes);
    }

    @Bean
    @ConditionalOnMissingBean
    public HttpTimeoutMatcher httpTimeoutMatcher(HttpTimeoutProperties properties) {
        return new HttpTimeoutMatcher(properties);
    }

    @Bean
    @ConditionalOnMissingBean(RestTemplate.class)
    public RestTemplate restTemplate(
            JsonMapper mapper,
            HttpTimeoutMatcher timeoutMatcher,
            ObjectProvider<ContextPropagationInterceptor> contextInterceptor) {
        var builder = OkHttpUtils.okHttpClientBuilder();
        contextInterceptor.ifAvailable(interceptor -> builder.interceptors().add(0, interceptor));
        var template = new EnhanceRestTemplate(builder.build(), timeoutMatcher);
        template.setErrorHandler(new RestTemplateErrorHandler());
        var converters = template.getMessageConverters();
        converters.removeIf(converter -> converter instanceof JacksonJsonHttpMessageConverter);
        converters.add(new JacksonJsonHttpMessageConverter(mapper));
        for (var converter : converters)
            if (converter instanceof StringHttpMessageConverter text)
                text.setDefaultCharset(StandardCharsets.UTF_8);
        converters.add(new TextPlainHttpMessageConverter(mapper));
        return template;
    }
}
