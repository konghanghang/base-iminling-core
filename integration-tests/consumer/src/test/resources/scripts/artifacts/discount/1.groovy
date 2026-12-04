import com.iminling.script.api.ScriptContext
import example.consumer.ConsumerScriptTest.DiscountRule

class CompanyDiscount implements DiscountRule {
    static class Params {
        BigDecimal rate
    }

    private final ScriptContext ctx

    CompanyDiscount(ScriptContext ctx) {
        this.ctx = ctx
    }

    @Override
    BigDecimal apply(BigDecimal amount) {
        return amount * ctx.params(Params).rate
    }
}
