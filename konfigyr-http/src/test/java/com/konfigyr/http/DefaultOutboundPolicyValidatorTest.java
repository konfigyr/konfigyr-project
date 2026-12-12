package com.konfigyr.http;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class DefaultOutboundPolicyValidatorTest {

	static final OutboundPolicy PERMIT = ignore -> true;
	static final OutboundPolicy REJECT = ignore -> false;
	static final OutboundPolicy HTTPS = uri -> "https".equals(uri.getScheme());
	static final OutboundPolicy EXAMPLE_HOST = uri -> "example.com".equals(uri.getHost());

	@Test
	@DisplayName("should not create validator without policies")
	void rejectsEmptyPolicies() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new DefaultOutboundPolicyValidator(List.of()))
				.withMessageContaining("can not be empty");
	}

	@Test
	@DisplayName("should permit URI when all policies permit it")
	void permitsWhenAllPoliciesPermit() {
		final OutboundPolicyValidator validator = new DefaultOutboundPolicyValidator(List.of(PERMIT, HTTPS, EXAMPLE_HOST));

		assertThat(validator.validate(URI.create("https://example.com"))).isTrue();
	}

	@Test
	@DisplayName("should reject URI when any of the policies rejects it")
	void rejectsWhenAnyPolicyRejects() {
		assertThat(new DefaultOutboundPolicyValidator(List.of(PERMIT, REJECT)).validate(URI.create("https://example.com")))
				.isFalse();

		assertThat(new DefaultOutboundPolicyValidator(List.of(HTTPS, EXAMPLE_HOST)).validate(URI.create("http://example.com")))
				.isFalse();

		assertThat(new DefaultOutboundPolicyValidator(List.of(HTTPS, EXAMPLE_HOST)).validate(URI.create("https://example.org")))
				.isFalse();
	}

	@Test
	@DisplayName("should validate URI that is given as a string")
	void validatesStringUri() {
		final OutboundPolicyValidator validator = new DefaultOutboundPolicyValidator(List.of(HTTPS, EXAMPLE_HOST));

		assertThat(validator.validate("https://example.com")).isTrue();
		assertThat(validator.validate("http://example.com")).isFalse();
		assertThat(validator.validate("https://example.org")).isFalse();
	}

	@Test
	@DisplayName("should reject string that is not a valid URI")
	void rejectsInvalidStringUri() {
		final OutboundPolicyValidator validator = new DefaultOutboundPolicyValidator(List.of(PERMIT));

		assertThat(validator.validate("https://exa mple.com")).isFalse();
		assertThat(validator.validate("https://example.com/%zz")).isFalse();
	}

}
