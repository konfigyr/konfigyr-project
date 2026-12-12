package com.konfigyr.pattern;

import com.google.re2j.Pattern;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NullMarked;

import java.io.Serial;
import java.util.regex.PatternSyntaxException;

/**
 * A {@link PatternMatcher} that is backed by the linear-time RE2/J regular expression engine.
 * <p>
 * The pattern length is limited by {@link #MAX_PATTERN_LENGTH} and the input length is limited by
 * {@link #MAX_INPUT_LENGTH}.
 *
 * @author Vladimir Spasic
 * @since 1.0
 */
@NullMarked
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class RE2PatternMatcher implements PatternMatcher {

	@Serial
	private static final long serialVersionUID = 7413906128455379561L;

	/**
	 * Maximum accepted pattern length, enforced at compile time.
	 */
	static final int MAX_PATTERN_LENGTH = 256;

	/**
	 * Maximum evaluated input length, longer inputs never match.
	 */
	static final int MAX_INPUT_LENGTH = 4096;

	/**
	 * Placeholder reported as the pattern of exceptions where the pattern itself is not useful or too large to log.
	 */
	private static final String IGNORED = "(ignored)";

	private final Pattern pattern;

	/**
	 * Compiles the pattern using the RE2/J engine.
	 *
	 * @param pattern the regular expression, can't be {@code null}
	 * @return the compiled matcher, never {@code null}
	 * @throws PatternSyntaxException if the pattern is blank, too long, invalid or too complex
	 */
	static PatternMatcher compile(String pattern) {
		if (pattern.isBlank()) {
			throw new PatternSyntaxException("The supplied pattern can not be blank", IGNORED, -1);
		}

		if (pattern.length() > MAX_PATTERN_LENGTH) {
			throw new PatternSyntaxException("Pattern too long (max " + MAX_PATTERN_LENGTH + " characters)", IGNORED, -1);
		}

		try {
			return new RE2PatternMatcher(Pattern.compile(pattern));
		} catch (com.google.re2j.PatternSyntaxException e) {
			throw new PatternSyntaxException(e.getMessage(), e.getPattern(), e.getIndex());
		} catch (StackOverflowError e) {
			throw new PatternSyntaxException("The supplied pattern is too complex", pattern, -1);
		}
	}

	@Override
	public String pattern() {
		return pattern.pattern();
	}

	@Override
	public boolean matches(CharSequence input) {
		if (input.length() > MAX_INPUT_LENGTH) {
			return false;
		}

		try {
			return pattern.matcher(input).matches();
		} catch (StackOverflowError e) {
			return false;
		}
	}

	@Override
	public String toString() {
		return pattern();
	}
}
