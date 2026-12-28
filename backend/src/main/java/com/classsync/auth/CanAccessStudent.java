package com.classsync.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * The single ownership rule: admins may access any student, students only themselves.
 * The method must have a parameter named studentId. authentication.name is the JWT subject, i.e. the user ID.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("hasRole('ADMIN') or #studentId.toString() == authentication.name")
public @interface CanAccessStudent {}
