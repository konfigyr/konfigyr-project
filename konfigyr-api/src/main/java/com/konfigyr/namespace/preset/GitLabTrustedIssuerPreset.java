package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import com.konfigyr.security.ClaimCondition;
import com.konfigyr.security.PatternClaimCondition;
import com.konfigyr.security.ValueClaimCondition;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@link TrustedIssuerPreset} for GitLab CI/CD that is created from a GitLab instance, a namespace path and
 * an audience.
 * <p>
 * The {@code instance_url} is the {@code https} URL of GitLab.com or of a self-managed instance. It is the
 * issuer of the tokens, stored with a lowercase scheme and host, and the keys are served from {@code /oauth/discovery/keys} of the instance.
 * <p>
 * The {@code namespace_path} is the path of the group or user that owns the projects. The issuer accepts only
 * tokens whose {@code namespace_path} claim is the entered path. The claim is compared case-sensitively and
 * exactly, so the projects of a subgroup are not matched by the path of its parent group.
 * <p>
 * The path can also be supplied as a pattern that must match the whole claim. A pattern lets one issuer
 * cover several groups or subgroups, but it is only checked for being a valid regular expression.
 * <p>
 * GitLab does not set a default audience, so the {@code audience} is the value that the jobs request
 * in the {@code aud} of their {@code id_tokens}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
final class GitLabTrustedIssuerPreset implements TrustedIssuerPreset {

	static final String ID = "gitlab";

	static final String INSTANCE_URL = "instance_url";

	static final String NAMESPACE_PATH = "namespace_path";

	static final String AUDIENCE = "audience";

	private static final Pattern PATH = Pattern.compile("^[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)*$");

	private static final List<Input> INPUTS = List.of(
			Input.of(INSTANCE_URL, InputType.TEXT),
			Input.of(NAMESPACE_PATH, InputType.TEXT, NAMESPACE_PATH, ConditionType.VALUE, ConditionType.PATTERN),
			Input.of(AUDIENCE, InputType.TEXT)
	);

	@Override
	public String id() {
		return ID;
	}

	@Override
	public String label() {
		return "GitLab CI/CD";
	}

	@Override
	public List<Input> inputs() {
		return INPUTS;
	}

	@Override
	public NamespaceTrustedIssuerDefinition apply(String name, Map<String, InputValue> values) {
		final String instance = instance(values.get(INSTANCE_URL).value());
		final String audience = StringUtils.strip(values.get(AUDIENCE).value());
		final ClaimCondition condition = condition(values.get(NAMESPACE_PATH));

		if (StringUtils.isBlank(audience)) {
			throw new TrustedIssuerPresetInputException(this, AUDIENCE, "must not be blank");
		}

		return NamespaceTrustedIssuerDefinition.builder()
				.name(name)
				.description(describe(condition, instance))
				.issuerUri(instance)
				.jwksUri(instance + "/oauth/discovery/keys")
				.allowedAudience(audience)
				.allowedAlgorithm(SignatureAlgorithm.RS256)
				.claimCondition(condition)
				.build();
	}

	private ClaimCondition condition(InputValue input) {
		final InputValue path = input.map(StringUtils::strip);

		if (path.type() == ConditionType.VALUE && !PATH.matcher(path.value()).matches()) {
			throw new TrustedIssuerPresetInputException(this, NAMESPACE_PATH,
					"must be the path of a GitLab group or user, such as group or group/subgroup");
		}

		try {
			return path.toClaimCondition(NAMESPACE_PATH);
		} catch (IllegalArgumentException ex) {
			throw new TrustedIssuerPresetInputException(this, NAMESPACE_PATH,
					"must be a valid regular expression for the path of a GitLab group or user");
		}
	}

	private static String describe(ClaimCondition condition, String instance) {
		if (condition instanceof PatternClaimCondition pattern) {
			return "GitLab CI/CD pipelines of paths matching " + pattern.pattern() + " on " + instance;
		}

		return "GitLab CI/CD pipelines of " + ((ValueClaimCondition) condition).value() + " on " + instance;
	}

	private String instance(String value) {
		try {
			final UriComponents uri = UriComponentsBuilder.fromUriString(value.strip()).build();

			if (!"https".equalsIgnoreCase(uri.getScheme()) || StringUtils.isBlank(uri.getHost())
					|| uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
				throw new IllegalArgumentException("Not a GitLab instance URL");
			}

			return UriComponentsBuilder.newInstance()
					.scheme("https")
					.host(uri.getHost().toLowerCase(Locale.ROOT))
					.port(uri.getPort())
					.replacePath(StringUtils.stripEnd(uri.getPath(), "/"))
					.build()
					.encode()
					.toUriString();
		} catch (IllegalArgumentException ex) {
			throw new TrustedIssuerPresetInputException(this, INSTANCE_URL,
					"must be the https URL of a GitLab instance, such as https://gitlab.com");
		}
	}

}
