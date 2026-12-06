package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashMap;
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

	private static final Map<String, InputType> INPUTS = declareInputs();

	private static Map<String, InputType> declareInputs() {
		final Map<String, InputType> inputs = new LinkedHashMap<>();
		inputs.put(INSTANCE_URL, InputType.TEXT);
		inputs.put(NAMESPACE_PATH, InputType.TEXT);
		inputs.put(AUDIENCE, InputType.TEXT);
		return Collections.unmodifiableMap(inputs);
	}

	@Override
	public String id() {
		return ID;
	}

	@Override
	public String label() {
		return "GitLab CI/CD";
	}

	@Override
	public Map<String, InputType> inputs() {
		return INPUTS;
	}

	@Override
	public NamespaceTrustedIssuerDefinition apply(String name, Map<String, String> values) {
		final String instance = instance(values.getOrDefault(INSTANCE_URL, StringUtils.EMPTY));
		final String audience = StringUtils.strip(values.get(AUDIENCE));
		final String path = StringUtils.strip(values.get(NAMESPACE_PATH));

		if (StringUtils.isBlank(path) || !PATH.matcher(path).matches()) {
			throw new TrustedIssuerPresetInputException(this, NAMESPACE_PATH,
					"must be the path of a GitLab group or user, such as group or group/subgroup");
		}

		if (StringUtils.isBlank(audience)) {
			throw new TrustedIssuerPresetInputException(this, AUDIENCE, "must not be blank");
		}

		return NamespaceTrustedIssuerDefinition.builder()
				.name(name)
				.description("GitLab CI/CD pipelines of " + path + " on " + instance)
				.issuerUri(instance)
				.jwksUri(instance + "/oauth/discovery/keys")
				.allowedAudience(audience)
				.allowedAlgorithm(SignatureAlgorithm.RS256)
				.customClaim("namespace_path", path)
				.build();
	}

	private String instance(String value) {
		final String url = value.strip().replaceAll("/+$", "");
		final URI uri = parse(url);

		if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
				|| uri.getQuery() != null || uri.getFragment() != null) {
			throw new TrustedIssuerPresetInputException(this, INSTANCE_URL,
					"must be the https URL of a GitLab instance, such as https://gitlab.com");
		}

		return "https://" + uri.getHost().toLowerCase(Locale.ROOT) + (uri.getPort() == -1 ? "" : ":" + uri.getPort())
				+ uri.getRawPath();
	}

	private static @Nullable URI parse(String value) {
		try {
			return URI.create(value);
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}

}
