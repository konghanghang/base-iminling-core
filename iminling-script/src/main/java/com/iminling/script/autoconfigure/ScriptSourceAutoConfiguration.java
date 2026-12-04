package com.iminling.script.autoconfigure;

import com.iminling.script.spi.ArtifactSource;
import com.iminling.script.spi.BindingSource;
import com.iminling.script.spi.FileScriptSource;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ResourceLoader;

import java.nio.file.Path;

/** 配置 app.script.location 时，从 classpath 或本地目录读取脚本。 */
@AutoConfiguration
@EnableConfigurationProperties(ScriptProperties.class)
public class ScriptSourceAutoConfiguration {
    private static final String CLASSPATH = "classpath:";

    @Bean
    @ConditionalOnProperty(prefix = "app.script", name = "location")
    @ConditionalOnMissingBean({ArtifactSource.class, BindingSource.class})
    public FileScriptSource fileScriptSource(ScriptProperties properties, ResourceLoader loader) {
        String location = properties.getLocation();
        if (!location.startsWith(CLASSPATH)) return FileScriptSource.ofDirectory(Path.of(location));
        String prefix = location.substring(CLASSPATH.length());
        return FileScriptSource.ofClasspath(
                loader.getClassLoader(), prefix.startsWith("/") ? prefix.substring(1) : prefix);
    }
}
