package com.iminling.web.annotation;

import com.iminling.web.constant.ResolveStrategy;

import java.lang.annotation.*;

@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface EnableResolve {
    ResolveStrategy value() default ResolveStrategy.RETURN_VALUE;
}
