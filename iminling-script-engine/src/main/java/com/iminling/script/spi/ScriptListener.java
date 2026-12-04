package com.iminling.script.spi;

import com.iminling.script.api.ScriptException;

import java.time.Duration;

/** 运行事件，用于指标和通知；抛出的异常只记录日志。 */
public interface ScriptListener {
    /**
     * 一次脚本调用结束。
     *
     * @param reason 失败原因，成功时为 null
     */
    default void onInvocation(
            String point, ScriptArtifact artifact, ScriptException.Reason reason, Duration elapsed) {}

    /** 脚本编译失败，同一扩展点的相同内容只通知一次，缓存淘汰后重新编译时除外。 */
    default void onCompileFailure(String point, ScriptArtifact artifact, ScriptException error) {}
}
