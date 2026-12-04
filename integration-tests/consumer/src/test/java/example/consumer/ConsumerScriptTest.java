package example.consumer;

import static org.assertj.core.api.Assertions.assertThat;

import com.iminling.script.api.ExtensionPoint;
import com.iminling.script.api.Scope;
import com.iminling.script.engine.ScriptRuntime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;

@SpringBootTest(
        classes = ConsumerScriptTest.Application.class,
        properties = "app.script.location=classpath:scripts")
class ConsumerScriptTest {
    @Autowired private ScriptRuntime runtime;

    @ExtensionPoint(name = "order.discount", timeout = "5s", scopes = {"company"})
    public interface DiscountRule {
        BigDecimal apply(BigDecimal amount);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Application {
        @Bean
        DiscountRule defaultDiscountRule() {
            return amount -> amount;
        }
    }

    @Test
    void usesBoundScriptAndFallsBackToDefaultBean() {
        BigDecimal amount = new BigDecimal("100");
        assertThat(runtime.get(DiscountRule.class, Scope.of("company", 1)).apply(amount))
                .isEqualByComparingTo("80");
        assertThat(runtime.get(DiscountRule.class, Scope.of("company", 2)).apply(amount))
                .isEqualByComparingTo("100");
    }
}
