package com.iminling.web.config.exception;

import com.iminling.web.notice.ErrorNotifier;
import com.iminling.web.trace.TraceIds;
import com.iminling.web.trace.TracePropagator;

import org.springframework.beans.factory.ObjectProvider;

import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.config.TaskManagementConfigUtils;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBean(name = TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME)
public class GlobalSpringErrorHandlerConfig {
    @Bean
    @ConditionalOnMissingBean(TaskScheduler.class)
    public ThreadPoolTaskScheduler taskScheduler(
            ErrorNotifier notifier, ObjectProvider<TracePropagator> trace) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("iminling-scheduled-");
        scheduler.setErrorHandler(new GlobalSpringErrorHandler(notifier));
        // 开启 traceId 时，每次执行定时任务使用新的 traceId
        if (trace.getIfAvailable() != null) scheduler.setTaskDecorator(TraceIds::withNewTrace);
        return scheduler;
    }
}
