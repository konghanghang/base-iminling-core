package com.iminling.web.log;

import static org.assertj.core.api.Assertions.assertThat;

import com.iminling.common.http.OkHttpLoggingInterceptor;
import com.iminling.common.http.OkHttpUtils;

import org.junit.jupiter.api.Test;

class HttpLogPropertiesTest {
    @Test
    void disablingRemovesLoggingInterceptor() {
        var properties = new HttpLogProperties();
        properties.setEnabled(false);
        var builder = OkHttpUtils.okHttpClientBuilder();
        properties.apply(builder);
        assertThat(builder.build().interceptors()).noneMatch(OkHttpLoggingInterceptor.class::isInstance);
    }

    @Test
    void enabledKeepsInterceptor() {
        var builder = OkHttpUtils.okHttpClientBuilder();
        new HttpLogProperties().apply(builder);
        assertThat(builder.build().interceptors()).anyMatch(OkHttpLoggingInterceptor.class::isInstance);
    }
}
