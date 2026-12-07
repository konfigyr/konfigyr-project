package com.konfigyr.pattern;

import org.jspecify.annotations.NullMarked;

import java.io.Serializable;

/**
 * Matches a candidate value against a precompiled, user-defined regular expression.
 * <p>
 * Patterns are supplied by users and inputs may be untrusted, so every implementation
 * <strong>must</strong> satisfy the following contract:
 * <ul>
 *   <li><b>Bounded evaluation time.</b> {@link #matches(CharSequence)} must complete in time
 *       linear in the length of the input. Implementations must be backed by a non-backtracking
 *       engine such as RE2/J ({@code com.google.re2j}). Backtracking engines such as
 *       {@code java.util.regex} must not be used, as a crafted pattern and input pair can
 *       cause exponential blowup (ReDoS).</li>
 *   <li><b>No uncontrolled failures.</b> {@code matches} must not throw an {@link Error} or any
 *       exception other than {@link NullPointerException} for a {@code null} input. Hostile
 *       input results in {@code false}.</li>
 *   <li><b>Compile-time validation.</b> Unsupported or unsafe syntax must be rejected when the
 *       matcher is created with a {@link java.util.regex.PatternSyntaxException}, never at match time.</li>
 * </ul>
 * <p>
 * Implementations must be immutable, thread-safe and {@link Serializable}. A matcher is meant to be
 * compiled once and shared, instead of being recompiled for each call.
 * <p>
 * Matching is a full match, the pattern must match the entire input. This is equivalent to
 * anchoring the pattern with {@code ^...$}.
 *
 * @author Vladimir Spasic
 * @since 1.0
 */
@NullMarked
public interface PatternMatcher extends Serializable {

	/**
	 * Compiles a user-supplied pattern into a thread-safe matcher with full-match semantics.
	 *
	 * @param pattern the regular expression, can't be {@code null}
	 * @return a thread-safe {@link PatternMatcher}
	 * @throws java.util.regex.PatternSyntaxException if the pattern is blank, longer than the maximum
	 * 		length, syntactically invalid, too complex, or uses unsupported syntax such as lookarounds
	 * 		or backreferences.
	 */
	static PatternMatcher compile(String pattern) {
		return RE2PatternMatcher.compile(pattern);
	}

	/**
	 * Returns the source regular expression that this matcher was compiled from.
	 *
	 * @return the regular expression, never {@code null}
	 */
	String pattern();

	/**
	 * Tests whether the given value matches the whole pattern.
	 * <p>
	 * The evaluation runs in time linear in {@code input.length()}.
	 *
	 * @param input the value to test, can't be {@code null}
	 * @return {@code true} if the input matches, {@code false} otherwise
	 * @throws NullPointerException if {@code input} is {@code null}
	 */
	boolean matches(CharSequence input);
}
