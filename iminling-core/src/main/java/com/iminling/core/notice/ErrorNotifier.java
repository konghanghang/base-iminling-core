package com.iminling.core.notice;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import org.springframework.core.env.Environment;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * 将异常发送给所有 {@link SendNoticeService}；需开启 errorHandler.enable 并配置 error.notice.user。
 *
 * <p>抑制窗口大于 0 时，同一异常类型与首帧在窗口内只通知一次，下次通知附带期间被抑制的次数。
 */
public class ErrorNotifier {
    private final Environment environment;
    private final List<SendNoticeService> services;
    private final Function<Throwable, String> renderer;
    private final Duration window;
    private final Cache<String, Window> windows;

    public ErrorNotifier(
            Environment environment,
            List<SendNoticeService> services,
            Function<Throwable, String> renderer,
            Duration window) {
        this.environment = environment;
        this.services = List.copyOf(services);
        this.renderer = renderer;
        this.window = window == null ? Duration.ZERO : window;
        this.windows =
                !this.window.isNegative() && !this.window.isZero()
                        ? Caffeine.newBuilder().maximumSize(1000).build()
                        : null;
    }

    /**
     * @param title 通知正文前的说明，例如请求路径；为 null 时正文只有堆栈
     */
    public void notify(String title, Throwable error) {
        send(key(error), suppressed -> content(title, renderer.apply(error), suppressed));
    }

    /**
     * 发送非异常类通知，开关、接收人与抑制规则与异常通知相同。
     *
     * @param key 抑制窗口内判定重复的标识
     */
    public void notifyMessage(String key, String message) {
        send(key, suppressed -> content(null, message, suppressed));
    }

    private void send(String key, IntFunction<String> body) {
        if (!environment.getProperty("errorHandler.enable", Boolean.class, false)) return;
        List<?> users = environment.getProperty("error.notice.user", List.class);
        if (users == null || users.isEmpty()) return;
        int suppressed = 0;
        if (windows != null) {
            suppressed = admit(key);
            if (suppressed < 0) return;
        }
        String content = body.apply(suppressed);
        try {
            for (SendNoticeService service : services)
                for (Object user : users) service.sendNotice(String.valueOf(user), content);
        } catch (RuntimeException sendError) {
            // 发送失败不占用抑制窗口，下次同类异常仍会尝试通知
            if (windows != null) windows.invalidate(key);
            throw sendError;
        }
    }

    // 返回 -1 表示窗口内重复，否则返回上个窗口被抑制的次数
    private int admit(String key) {
        long now = System.nanoTime();
        int[] result = {0};
        windows.asMap()
                .compute(
                        key,
                        (k, current) -> {
                            if (current != null && now - current.start < window.toNanos()) {
                                current.suppressed++;
                                result[0] = -1;
                                return current;
                            }
                            result[0] = current == null ? 0 : current.suppressed;
                            return new Window(now);
                        });
        return result[0];
    }

    private static String content(String title, String detail, int suppressed) {
        StringBuilder text = new StringBuilder();
        if (title != null) text.append(title).append('\n');
        text.append(detail);
        if (suppressed > 0)
            text.append("\n上个抑制窗口内另有 ").append(suppressed).append(" 次相同通知未发送");
        return text.toString();
    }

    private static String key(Throwable error) {
        StackTraceElement[] frames = error.getStackTrace();
        return error.getClass().getName() + "@" + (frames.length == 0 ? "" : frames[0]);
    }

    private static final class Window {
        private final long start;
        private int suppressed;

        private Window(long start) {
            this.start = start;
        }
    }
}
