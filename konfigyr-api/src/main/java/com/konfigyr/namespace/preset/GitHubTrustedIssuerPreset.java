package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@link TrustedIssuerPreset} for GitHub Actions that is created from the name of a GitHub organization or user.
 * <p>
 * The {@code owner} must be a valid GitHub account name. The issuer accepts only tokens of workflows whose
 * {@code repository_owner} claim is the owner, which is compared case-sensitively as it is entered.
 * <p>
 * The audience is {@code https://github.com/<owner>}, which is the audience that GitHub puts into the tokens
 * of workflows that don't request another one.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
final class GitHubTrustedIssuerPreset implements TrustedIssuerPreset {

	static final String ID = "github";

	static final String OWNER = "owner";

	static final String OWNER_CLAIM = "repository_owner";

	private static final String ISSUER = "https://token.actions.githubusercontent.com";

	private static final Pattern OWNER_NAME = Pattern.compile("^(?=.{1,39}$)[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*$");

	private static final List<Input> INPUTS = List.of(Input.of(OWNER, InputType.TEXT, OWNER_CLAIM, ConditionType.VALUE));

	@Override
	public String id() {
		return ID;
	}

	@Override
	public String label() {
		return "GitHub Actions";
	}

	@Override
	public List<Input> inputs() {
		return INPUTS;
	}

	@Override
	public NamespaceTrustedIssuerDefinition apply(String name, Map<String, InputValue> values) {
		final InputValue input = values.get(OWNER).map(StringUtils::strip);

		if (!OWNER_NAME.matcher(input.value()).matches()) {
			throw new TrustedIssuerPresetInputException(this, OWNER, "must be the name of a GitHub organization or user");
		}

		return NamespaceTrustedIssuerDefinition.builder()
				.name(name)
				.description("GitHub Actions workflows of " + input.value())
				.issuerUri(ISSUER)
				.jwksUri(ISSUER + "/.well-known/jwks")
				.allowedAudience("https://github.com/" + input.value())
				.allowedAlgorithm(SignatureAlgorithm.RS256)
				.claimCondition(input.toClaimConditionDefinition(OWNER_CLAIM))
				.build();
	}

}
