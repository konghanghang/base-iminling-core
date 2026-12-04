package com.iminling.core.config.exception;

import com.iminling.core.notice.SendNoticeService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.util.ErrorHandler;

import java.util.List;
import java.util.function.Function;

public class GlobalSpringErrorHandler implements ErrorHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalSpringErrorHandler.class);
    private final ConfigurableEnvironment environment;
    private final List<SendNoticeService> services;
    private final Function<Throwable, String> renderer;

    public GlobalSpringErrorHandler(
            ConfigurableEnvironment environment,
            List<SendNoticeService> services,
            Function<Throwable, String> renderer) {
        this.environment = environment;
        this.services = List.copyOf(services);
        this.renderer = renderer;
    }

    @Override
    public void handleError(Throwable error) {
        LOG.error("Unexpected error occurred in scheduled task", error);
        if (!environment.getProperty("errorHandler.enable", Boolean.class, false)) return;
        List<?> users = environment.getProperty("error.notice.user", List.class);
        if (users == null || users.isEmpty()) return;
        String content = renderer.apply(error);
        for (SendNoticeService service : services)
            for (Object user : users) service.sendNotice(String.valueOf(user), content);
    }
}
