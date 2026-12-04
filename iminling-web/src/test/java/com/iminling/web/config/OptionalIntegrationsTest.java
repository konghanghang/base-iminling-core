package com.iminling.web.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.iminling.web.config.feign.CustomizeFeignAutoConfiguration;
import com.iminling.web.config.mybatis.CustomizeMybatisConfig;
import com.iminling.web.routing.TagRoutingAutoConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

class OptionalIntegrationsTest {
    @Test
    void startsWithoutMybatisOrFeignOnTheClasspath() {
        new WebApplicationContextRunner()
                .withClassLoader(
                        new FilteredClassLoader(
                                "com.baomidou",
                                "org.apache.ibatis",
                                "feign",
                                "org.springframework.cloud"))
                .withConfiguration(
                        AutoConfigurations.of(
                                WebBeanAutoConfiguration.class,
                                CustomizeMvcAutoConfiguration.class,
                                CustomizeMybatisConfig.class,
                                CustomizeFeignAutoConfiguration.class,
                                TagRoutingAutoConfiguration.class))
                .withPropertyValues("app.tag-routing.enabled=true")
                .run(
                        context -> {
                            assertThat(context)
                                    .hasNotFailed()
                                    .hasSingleBean(GlobalInterceptor.class);
                            assertThat(context)
                                    .doesNotHaveBean("mybatisPlusInterceptor")
                                    .doesNotHaveBean("feignClient");
                        });
    }
}
