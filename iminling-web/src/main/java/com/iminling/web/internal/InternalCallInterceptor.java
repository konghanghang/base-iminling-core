package com.iminling.web.internal;

import okhttp3.Interceptor;
import okhttp3.Response;

import java.io.IOException;

/** 在出站请求上标记内部调用；调用方已设置同名头时不覆盖。标记不能作为鉴权依据。 */
public class InternalCallInterceptor implements Interceptor {
    private final String header;

    public InternalCallInterceptor(String header) {
        this.header = header;
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        if (chain.request().header(header) != null) return chain.proceed(chain.request());
        return chain.proceed(chain.request().newBuilder().header(header, "true").build());
    }
}
