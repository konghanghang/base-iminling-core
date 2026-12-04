package com.iminling.script.spi;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** 脚本绑定存储。 */
@FunctionalInterface
public interface BindingSource {
    /**
     * 精确查找一个范围的启用绑定，回退由引擎处理。
     *
     * @param scope 按扩展点声明顺序排列的维度和值；扩展点未声明维度时为空
     * @return 不存在时返回 null，读取失败抛出异常
     */
    ScriptBinding find(String point, Map<String, String> scope) throws Exception;

    /** 列出扩展点已有绑定的范围，用于启动时预编译；不支持时返回空列表。 */
    default Collection<Map<String, String>> scopes(String point) throws Exception {
        return List.of();
    }
}
