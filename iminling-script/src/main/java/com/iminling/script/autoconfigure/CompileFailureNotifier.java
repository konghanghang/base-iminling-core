package com.iminling.script.autoconfigure;

import com.iminling.script.api.ScriptException;
import com.iminling.script.spi.ScriptArtifact;
import com.iminling.script.spi.ScriptListener;
import com.iminling.web.notice.ErrorNotifier;

import org.springframework.beans.factory.ObjectProvider;

/** 通过错误通知发送脚本编译失败，开关、接收人和抑制规则与其他错误通知相同。 */
class CompileFailureNotifier implements ScriptListener {
    private final ObjectProvider<ErrorNotifier> notifier;

    CompileFailureNotifier(ObjectProvider<ErrorNotifier> notifier) {
        this.notifier = notifier;
    }

    @Override
    public void onCompileFailure(String point, ScriptArtifact artifact, ScriptException error) {
        ErrorNotifier current = notifier.getIfAvailable();
        if (current == null) return;
        // 编译错误会带出脚本源码片段，通知中只保留定位信息
        current.notifyMessage(
                "script-compile:" + point + ":" + artifact.getSha256(),
                "脚本编译失败\n扩展点: " + point + "\n制品: " + artifact.getName() + ":"
                        + artifact.getVersion() + "\n详情见应用日志");
    }
}
