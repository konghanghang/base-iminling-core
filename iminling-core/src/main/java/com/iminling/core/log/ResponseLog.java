package com.iminling.core.log;

import com.iminling.common.json.JsonUtil;

import jakarta.servlet.http.*;

import lombok.Getter;
import lombok.Setter;

import java.util.LinkedHashMap;

@Getter
@Setter
public class ResponseLog {
    private String type;
    private String uri, httpMethod, message, header, error, requestBody, responseBody;
    private Integer respStatus;
    private int status;
    private long time;

    public ResponseLog() {
        this("spring");
    }

    public ResponseLog(String type) {
        this.type = type;
    }

    public void wrap(
            HttpServletRequest request,
            HttpServletResponse response,
            String requestBody,
            String responseBody,
            String error,
            long time,
            RequestLogPolicy policy) {
        uri = request.getRequestURI();
        httpMethod = request.getMethod();
        respStatus = response.getStatus();
        status = response.getStatus();
        this.time = time;
        message = "";
        var headers = new LinkedHashMap<String, String>();
        response.getHeaderNames()
                .forEach(
                        name -> {
                            if (!policy.isIgnoredHeader(name))
                                headers.put(
                                        name, policy.headerValue(name, response.getHeader(name)));
                        });
        header = JsonUtil.obj2Str(headers);
        this.error = error;
        this.requestBody = policy.truncate(requestBody);
        this.responseBody = policy.truncate(responseBody);
    }

    @Override
    public String toString() {
        return "Log_1 " + JsonUtil.obj2Str(this);
    }
}
