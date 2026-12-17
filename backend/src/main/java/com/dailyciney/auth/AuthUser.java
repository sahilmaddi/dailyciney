package com.dailyciney.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injects the signed-in {@link com.dailyciney.model.AppUser} into a controller method.
 * With {@code required = true} (the default) the request fails with 401 when nobody is signed in;
 * with {@code required = false} the parameter is null for guests.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuthUser {
    boolean required() default true;
}
