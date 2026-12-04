package com.iminling.script.web;

import com.iminling.script.api.Capability;
import com.iminling.script.api.ExtensionPoint;

/** 按客户定制对外接口的扩展点，同一次请求的两个方法使用同一个脚本版本，但不是同一个实例。 */
@ExtensionPoint(
        name = ApiScript.POINT,
        timeout = "2s",
        scopes = {ApiScript.API, ApiScript.CUSTOMER},
        isolateBy = ApiScript.CUSTOMER,
        capabilities = {
            Capability.HTTP,
            Capability.CRYPTO,
            Capability.SECRETS,
            Capability.CACHE
        })
public interface ApiScript {
    String POINT = "api.customize";
    /** 接口维度，值的格式为“方法 路径模板”，例如 POST /v1/task/{id}。 */
    String API = "api";
    /** 客户维度，值由 {@link ApiCustomerResolver} 返回。 */
    String CUSTOMER = "customer";

    /** 在参数绑定之前处理请求，返回 null 按失败处理。 */
    ApiRequestResult handleRequest(ApiRequest request);

    /** 处理 JSON 响应，包括业务错误响应；未实现时原样返回，实现后返回 null 按失败处理。 */
    default ApiResponseResult handleResponse(ApiResponse response) {
        return ApiResponseResult.unchanged();
    }
}
