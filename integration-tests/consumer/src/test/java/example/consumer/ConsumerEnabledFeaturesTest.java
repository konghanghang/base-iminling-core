package example.consumer;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.http.*;

/** 在真实 JAR 上验证显式开启的上下文传播与 HTTP 超时规则。 */
@SpringBootTest(
        classes = ConsumerEnabledFeaturesTest.Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "app.context.enabled=true",
            "app.context.headers=X-Tenant",
            "app.http.timeout.enabled=true",
            "app.http.timeout.rules[0].path=/slow",
            "app.http.timeout.rules[0].read=100ms"
        })
class ConsumerEnabledFeaturesTest {
    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(Controller.class)
    static class Application {}

    @RestController
    static class Controller {
        @Autowired RestTemplate template;

        @GetMapping("/forward")
        public String forward(@RequestParam int port) {
            return template.getForObject("http://localhost:" + port + "/echo", String.class);
        }

        @GetMapping("/echo")
        public String echo(@RequestHeader(value = "X-Tenant", required = false) String tenant) {
            return String.valueOf(tenant);
        }

        @GetMapping("/slow")
        public String slow() throws InterruptedException {
            Thread.sleep(500);
            return "late";
        }
    }

    @LocalServerPort int port;
    @Autowired RestTemplate template;

    @Test
    void propagatesConfiguredHeaderThroughDefaultRestTemplate() throws Exception {
        HttpRequest request =
                HttpRequest.newBuilder(URI.create(url("/forward?port=" + port)))
                        .header("X-Tenant", "tenant-a")
                        .build();
        var response =
                HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        assertEquals("tenant-a", response.body());
    }

    @Test
    void appliesConfiguredReadTimeout() {
        assertThrows(
                ResourceAccessException.class,
                () -> template.getForObject(url("/slow"), String.class));
        assertEquals("null", template.getForObject(url("/echo"), String.class));
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
