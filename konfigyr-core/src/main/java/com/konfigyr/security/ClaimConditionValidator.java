package com.konfigyr.security;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.ClaimAccessor;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.util.Assert;

import java.net.URI;
import java.net.URL;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An {@link OAuth2TokenValidator} that evaluates {@link ClaimCondition conditions} against the claims
 * of a subject token.
 * <p>
 * The evaluator resolves the {@link ClaimCondition#claim() claim path} of each condition and
 * lets the condition test the resolved value:
 * <ul>
 *     <li>the path is first looked up as a claim name, so names that contain dots, such as URLs,
 *     can be used as they are;</li>
 *     <li>otherwise the path is resolved through nested claims, where every claim name along
 *     the path may itself contain dots, for example {@code https://sts.amazonaws.com/.principal_tags.team};</li>
 *     <li>a condition on a claim that the token doesn't carry is not satisfied;</li>
 *     <li>the claim is converted to the text values that it carries: strings, numbers, booleans, URIs and
 *     URLs are compared by their text, the scalar elements of an array claim are all taken, and any other
 *     value is ignored, so a claim without such a value is not satisfied.</li>
 * </ul>
 * <p>
 * The validator is immutable and can be reused to validate many tokens.
 * <p>
 * The token type is bound to {@link ClaimAccessor} and {@link OAuth2Token} so that it can validate
 * a decoded JWT without this module depending on the JOSE support.
 *
 * @param <T> the type of the validated token
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public final class ClaimConditionValidator<T extends ClaimAccessor & OAuth2Token> implements OAuth2TokenValidator<T> {

	private static final String ERROR_URI = "https://datatracker.ietf.org/doc/html/rfc8693#section-2.2.2";

	private final List<ClaimCondition> conditions;

	/**
	 * Creates a new validator for the given conditions.
	 *
	 * @param conditions the conditions that must all be satisfied, can't be {@literal null}
	 */
	public ClaimConditionValidator(Collection<? extends ClaimCondition> conditions) {
		Assert.notNull(conditions, "Claim conditions must not be null");
		this.conditions = List.copyOf(conditions);
	}

	/**
	 * Validates the claims of the given subject token against all the conditions.
	 * <p>
	 * All the conditions must be satisfied. The result is a failure with an {@code invalid_request}
	 * error that names the claim of the first condition that is not satisfied. The expected value is
	 * not part of the error. Without any condition there is nothing to fail, so the result is a success.
	 *
	 * @param token the subject token to be validated, can't be {@literal null}
	 * @return the validation result, never {@literal null}
	 */
	@Override
	public OAuth2TokenValidatorResult validate(T token) {
		final Map<String, Object> claims = token.getClaims();

		for (final ClaimCondition condition : conditions) {
			if (!matches(claims, condition)) {
				return OAuth2TokenValidatorResult.failure(new OAuth2Error(
						OAuth2ErrorCodes.INVALID_REQUEST,
						"Subject token claim '%s' does not satisfy the required condition".formatted(condition.claim()),
						ERROR_URI
				));
			}
		}

		return OAuth2TokenValidatorResult.success();
	}

	private static boolean matches(Map<String, Object> claims, ClaimCondition condition) {
		final List<String> values = toText(resolve(claims, condition.claim()));
		return !values.isEmpty() && condition.matches(values);
	}

	private static List<String> toText(@Nullable Object claim) {
		if (claim instanceof Collection<?> elements) {
			return elements.stream().map(ClaimConditionValidator::scalarToText)
					.filter(Objects::nonNull)
					.toList();
		}

		final String text = scalarToText(claim);
		return text == null ? List.of() : List.of(text);
	}

	private static @Nullable String scalarToText(@Nullable Object value) {
		if (value instanceof CharSequence || value instanceof Number || value instanceof Boolean
				|| value instanceof URI || value instanceof URL) {
			return value.toString();
		}

		return null;
	}

	private static @Nullable Object resolve(Map<String, Object> claims, String path) {
		final Object direct = claims.get(path);

		if (direct != null) {
			return direct;
		}

		// try the longest claim name first, so the dots of a claim name are not taken as a path separator
		for (int index = path.lastIndexOf('.'); index > 0; index = path.lastIndexOf('.', index - 1)) {
			if (claims.get(path.substring(0, index)) instanceof Map<?, ?> nested) {
				final Object value = resolve(asClaims(nested), path.substring(index + 1));

				if (value != null) {
					return value;
				}
			}
		}

		return null;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asClaims(Map<?, ?> nested) {
		return (Map<String, Object>) nested;
	}

}
