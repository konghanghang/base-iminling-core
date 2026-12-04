package com.iminling.script.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

class FileScriptSourceTest {
    @Test
    void readsArtifactsAndBindingsInsideRootOnly(@TempDir Path temp) throws Exception {
        Path root = temp.resolve("scripts");
        Files.createDirectories(root.resolve("artifacts/demo"));
        Files.createDirectories(root.resolve("bindings/p.one"));
        Files.writeString(root.resolve("artifacts/demo/1.0.groovy"), "class A { }");
        Files.writeString(temp.resolve("x.groovy"), "class X { }");
        Files.writeString(
                root.resolve("bindings/p.one/task=9,company=1.properties"),
                "artifact=demo\nversion=1.0\nparams={\"a\":\"中\"}\nsecrets=k1, k2\nhosts=API.example\n");
        Files.writeString(root.resolve("bindings/p.one/default.properties"), "artifact=demo\n");
        FileScriptSource source = FileScriptSource.ofDirectory(root);

        assertThat(source.get("demo", "1.0").getSource()).isEqualTo("class A { }");
        assertThat(source.get("demo", "2.0")).isNull();
        assertThat(source.get("..", "x")).isNull();
        assertThat(source.get("demo", "../../../x")).isNull();

        Map<String, String> scope = new LinkedHashMap<>();
        scope.put("task", "9");
        scope.put("company", "1");
        ScriptBinding binding = source.find("p.one", scope);
        assertThat(binding.getParams()).isEqualTo("{\"a\":\"中\"}");
        assertThat(binding.getSecrets()).containsExactlyInAnyOrder("k1", "k2");
        assertThat(binding.getAllowedHosts()).containsExactly("api.example");
        assertThat(source.find("p.one", Map.of("company", "../1"))).isNull();
        Files.writeString(
                root.resolve("bindings/p.one/api=POST+%2Fv1%2Ftask.properties"),
                "artifact=demo\nversion=1.0\n");
        assertThat(source.find("p.one", Map.of("api", "POST /v1/task"))).isNotNull();
        assertThatThrownBy(() -> source.find("p.one", Map.of())).hasMessageContaining("缺少 version");
    }
}
