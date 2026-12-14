package com.konfigyr.artifactory;

import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when a {@link ArtifactVisibility#PRIVATE private} artifact can not be created or
 * owned because of the {@link ArtifactoryFeatures#PRIVATE_ARTIFACTS_COUNT} feature of the
 * {@link com.konfigyr.namespace.Namespace}.
 * <p>
 * This exception carries an {@link ErrorCode} that identifies the reason why the artifact was rejected.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see ErrorCode
 **/
@NullMarked
public class ArtifactLimitReachedException extends ArtifactoryException {

	@Serial
	private static final long serialVersionUID = 5348120937745102263L;

	private final ErrorCode code;

	/**
	 * Creates a new {@link ArtifactLimitReachedException} for the {@link ErrorCode} and the namespace
	 * that can not own more private artifacts.
	 *
	 * @param code the reason why the artifact was rejected, cannot be {@literal null}.
	 * @param namespace the namespace slug, cannot be {@literal null}.
	 */
	public ArtifactLimitReachedException(ErrorCode code, String namespace) {
		super(HttpStatus.BAD_REQUEST, code.message + ": " + namespace);
		this.code = code;
		getBody().setProperty("code", code.name());
	}

	/**
	 * Returns the reason why the artifact was rejected.
	 *
	 * @return the error code, never {@literal null}
	 */
	public ErrorCode getCode() {
		return code;
	}

	@Override
	public String getDetailMessageCode() {
		return "problemDetail." + getClass().getName() + "." + code.name();
	}

	@Override
	public String getTitleMessageCode() {
		return "problemDetail.title." + getClass().getName() + "." + code.name();
	}

	/**
	 * Enumeration of error codes that identify the reason why an {@link ArtifactLimitReachedException}
	 * was thrown.
	 */
	public enum ErrorCode {

		/**
		 * The namespace does not have the {@link ArtifactoryFeatures#PRIVATE_ARTIFACTS_COUNT} feature
		 * in its plan, meaning that private artifacts are not available under the current plan.
		 */
		NOT_ALLOWED("Private artifacts are not available under the current plan"),

		/**
		 * The namespace has reached the maximum number of private artifacts defined by its
		 * {@link ArtifactoryFeatures#PRIVATE_ARTIFACTS_COUNT} feature limit.
		 */
		LIMIT_REACHED("Maximum number of private artifacts has been reached"),

		/**
		 * The receiving namespace of an ownership transfer does not have the
		 * {@link ArtifactoryFeatures#PRIVATE_ARTIFACTS_COUNT} feature in its plan.
		 */
		TRANSFER_NOT_ALLOWED("The receiving namespace can not own private artifacts under its current plan"),

		/**
		 * The private artifacts of an ownership transfer would exceed the
		 * {@link ArtifactoryFeatures#PRIVATE_ARTIFACTS_COUNT} feature limit of the receiving namespace.
		 */
		TRANSFER_LIMIT_REACHED("The receiving namespace would exceed its maximum number of private artifacts");

		private final String message;

		ErrorCode(String message) {
			this.message = message;
		}
	}

}
