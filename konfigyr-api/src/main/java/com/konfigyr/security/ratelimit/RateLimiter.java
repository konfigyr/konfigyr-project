package com.konfigyr.security.ratelimit;

import com.konfigyr.entity.EntityId;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;

import java.util.function.Supplier;

@NullMarked
public interface RateLimiter {

	RateLimitDecision acquire(Supplier<@Nullable Authentication> authentication);

}
