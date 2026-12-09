package com.konfigyr.http;

import org.jspecify.annotations.NullMarked;
import org.springframework.util.Assert;

import java.net.URI;
import java.util.Collection;

/**
 * Default {@link OutboundPolicyValidator} that permits a {@link URI} only when every
 * configured {@link OutboundPolicy} permits it.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public class DefaultOutboundPolicyValidator implements OutboundPolicyValidator {

	private final Collection<OutboundPolicy> policies;

	/**
	 * Creates a new validator that is backed by the given policies.
	 *
	 * @param policies the policies to be applied, can't be empty
	 * @throws IllegalArgumentException when the policies are empty
	 */
	public DefaultOutboundPolicyValidator(Collection<OutboundPolicy> policies) {
		Assert.notEmpty(policies, "Outbound policies can not be empty");
		this.policies = policies;
	}

	@Override
	public boolean validate(URI uri) {
		return policies.stream().allMatch(policy -> policy.permits(uri));
	}

}
