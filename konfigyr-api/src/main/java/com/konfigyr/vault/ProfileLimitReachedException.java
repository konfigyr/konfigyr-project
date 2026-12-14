package com.konfigyr.vault;

import com.konfigyr.entity.EntityId;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when a {@link Profile} can not be created because of the
 * {@link VaultFeatures#PROFILES_COUNT} feature of the {@link com.konfigyr.namespace.Namespace}.
 * <p>
 * This exception carries an {@link ErrorCode} that identifies the reason why the profile could
 * not be created.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see ErrorCode
 **/
@NullMarked
public class ProfileLimitReachedException extends VaultException {

	@Serial
	private static final long serialVersionUID = 3318046259127730561L;

	private final ErrorCode code;

	/**
	 * Creates a new {@link ProfileLimitReachedException} for the {@link ErrorCode} and the
	 * {@link com.konfigyr.namespace.Service} that can not create a new profile.
	 *
	 * @param code the reason why the profile can not be created, cannot be {@literal null}.
	 * @param service the identifier of the service, cannot be {@literal null}.
	 */
	public ProfileLimitReachedException(ErrorCode code, EntityId service) {
		super(HttpStatus.BAD_REQUEST, code.message + ": " + service);
		this.code = code;
		getBody().setProperty("code", code.name());
	}

	/**
	 * Returns the reason why the profile can not be created.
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
	 * Enumeration of error codes that identify the reason why a {@link ProfileLimitReachedException}
	 * was thrown.
	 */
	public enum ErrorCode {

		/**
		 * The namespace does not have the {@link VaultFeatures#PROFILES_COUNT} feature in its plan,
		 * meaning that profiles can not be created under the current plan.
		 */
		NOT_ALLOWED("Profiles can not be created under the current plan"),

		/**
		 * The service has reached the maximum number of profiles defined by the
		 * {@link VaultFeatures#PROFILES_COUNT} feature limit.
		 */
		LIMIT_REACHED("Maximum number of profiles has been reached");

		private final String message;

		ErrorCode(String message) {
			this.message = message;
		}
	}

}
