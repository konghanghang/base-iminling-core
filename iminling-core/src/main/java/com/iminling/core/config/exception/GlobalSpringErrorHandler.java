package com.iminling.core.config.exception;

import com.iminling.core.notice.ErrorNotifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.ErrorHandler;

public class GlobalSpringErrorHandler implements ErrorHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalSpringErrorHandler.class);
    private final ErrorNotifier notifier;

    public GlobalSpringErrorHandler(ErrorNotifier notifier) {
        this.notifier = notifier;
    }

    @Override
    public void handleError(Throwable error) {
        LOG.error("Unexpected error occurred in scheduled task", error);
        notifier.notify(null, error);
    }
}
