package com.iminling.script.spi;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 从 classpath 或本地目录读取制品和绑定，用于开发、测试和示例。
 *
 * <ul>
 *   <li>制品：{@code artifacts/<名称>/<版本>.groovy}
 *   <li>绑定：{@code bindings/<扩展点>/<维度>=<值>,<维度>=<值>.properties}，没有维度时为 {@code default.properties}
 * </ul>
 *
 * 范围值按 URL 编码，例如 {@code POST /v1/task} 写作 {@code POST+%2Fv1%2Ftask}。绑定文件的键为 artifact、version、params、secrets 和 hosts，后两项用逗号分隔。
 */
public final class FileScriptSource implements ArtifactSource, BindingSource {
    private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9._-]*");
    private final Reader reader;

    private FileScriptSource(Reader reader) {
        this.reader = reader;
    }

    public static FileScriptSource ofDirectory(Path root) {
        return new FileScriptSource(
                path -> {
                    Path file = root.resolve(path);
                    return Files.isRegularFile(file) ? Files.newInputStream(file) : null;
                });
    }

    /**
     * @param prefix classpath 下的目录，不以斜杠开头
     */
    public static FileScriptSource ofClasspath(ClassLoader loader, String prefix) {
        String root = prefix.isEmpty() || prefix.endsWith("/") ? prefix : prefix + "/";
        return new FileScriptSource(path -> loader.getResourceAsStream(root + path));
    }

    @Override
    public ScriptArtifact get(String name, String version) throws IOException {
        if (!isSafe(name) || !isSafe(version)) return null;
        try (InputStream input = reader.open("artifacts/" + name + "/" + version + ".groovy")) {
            if (input == null) return null;
            String source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            return new ScriptArtifact(name, version, source);
        }
    }

    @Override
    public ScriptBinding find(String point, Map<String, String> scope) throws IOException {
        if (!isSafe(point)) return null;
        String name =
                scope.isEmpty()
                        ? "default"
                        : scope.entrySet().stream()
                                // 范围值来自业务数据，编码后不会拼出目录之外的路径
                                .map(entry -> entry.getKey() + "=" + encode(entry.getValue()))
                                .collect(Collectors.joining(","));
        String path = "bindings/" + point + "/" + name + ".properties";
        try (InputStream input = reader.open(path)) {
            if (input == null) return null;
            Properties values = new Properties();
            values.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            return new ScriptBinding(
                    required(values, "artifact", path),
                    required(values, "version", path),
                    values.getProperty("params"),
                    split(values.getProperty("secrets")),
                    split(values.getProperty("hosts")));
        }
    }

    private static String required(Properties values, String key, String path) throws IOException {
        String value = values.getProperty(key);
        if (value == null || value.isBlank()) throw new IOException(path + " 缺少 " + key);
        return value.trim();
    }

    private static List<String> split(String text) {
        if (text == null) return List.of();
        return Arrays.stream(text.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static boolean isSafe(String segment) {
        return SEGMENT.matcher(segment).matches();
    }

    @FunctionalInterface
    private interface Reader {
        InputStream open(String path) throws IOException;
    }
}
