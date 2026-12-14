package com.konfigyr.artifactory;

import com.konfigyr.feature.Features;
import com.konfigyr.feature.LimitedFeatureValue;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;

/**
 * Component that enforces the {@link ArtifactoryFeatures#PRIVATE_ARTIFACTS_COUNT} limit of a namespace.
 * <p>
 * The count of the private artifacts and the later insert or update are not atomic, so concurrent
 * requests can exceed the limit by one.
 * <p>
 * Private artifacts that are reserved by pending ownership transfers can be passed to the check, so they count
 * against the limit together with the artifacts that the owner already holds.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ArtifactLimits {

	private final Features features;
	private final ArtifactoryQueries queries;

	/**
	 * Asserts that the {@link Owner} can own the given number of additional private artifacts.
	 *
	 * @param owner the namespace that would own the artifacts, cannot be {@literal null}.
	 * @param additional the number of artifacts that would become private for the owner.
	 * @throws ArtifactLimitReachedException when the plan has no value or the limit would be exceeded.
	 */
	public void assertPrivateCapacity(Owner owner, int additional) {
		assertPrivateCapacity(owner, additional, 0,
				ArtifactLimitReachedException.ErrorCode.NOT_ALLOWED,
				ArtifactLimitReachedException.ErrorCode.LIMIT_REACHED
		);
	}

	/**
	 * Asserts that the {@link Owner} can own the given number of additional private artifacts and
	 * reports a failure with the given error codes.
	 *
	 * @param owner the namespace that would own the artifacts, cannot be {@literal null}.
	 * @param additional the number of artifacts that would become private for the owner.
	 * @param reserved the number of private artifacts that are reserved for the owner by pending transfers.
	 * @param notAllowed the error code used when the plan has no value, cannot be {@literal null}.
	 * @param limitReached the error code used when the limit would be exceeded, cannot be {@literal null}.
	 * @throws ArtifactLimitReachedException when the plan has no value or the limit would be exceeded.
	 */
	public void assertPrivateCapacity(
			Owner owner,
			int additional,
			int reserved,
			ArtifactLimitReachedException.ErrorCode notAllowed,
			ArtifactLimitReachedException.ErrorCode limitReached
	) {
		if (additional <= 0) {
			return;
		}

		log.debug("Checking if Namespace({}) can own {} additional private artifacts", owner.slug(), additional);

		final LimitedFeatureValue feature = features.get(owner.slug(), ArtifactoryFeatures.PRIVATE_ARTIFACTS_COUNT)
				.orElseThrow(() -> new ArtifactLimitReachedException(notAllowed, owner.slug()));

		if (feature.isUnlimited()) {
			return;
		}

		if (queries.countPrivateArtifacts(owner) + reserved + additional > feature.get()) {
			throw new ArtifactLimitReachedException(limitReached, owner.slug());
		}
	}

}
