package com.konfigyr.kms;

import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when a {@link KeysetMetadata keyset} can not be created because of the
 * {@link KmsFeatures#KEYSETS_COUNT} feature of the {@link com.konfigyr.namespace.Namespace}.
 * <p>
 * This exception carries an {@link ErrorCode} that identifies the reason why the keyset could
 * not be created.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see ErrorCode
 **/
@NullMarked
public class KeysetLimitReachedException extends KeysetManagementException {

	@Serial
	private static final long serialVersionUID = 4172907451836028491L;

	private final ErrorCode code;

	/**
	 * Creates a new {@link KeysetLimitReachedException} for the {@link ErrorCode} and the namespace
	 * that can not create a new keyset.
	 *
	 * @param code the reason why the keyset can not be created, cannot be {@literal null}.
	 * @param namespace the namespace slug, cannot be {@literal null}.
	 */
	public KeysetLimitReachedException(ErrorCode code, String namespace) {
		super(HttpStatus.BAD_REQUEST, code.message + ": " + namespace);
		this.code = code;
		getBody().setProperty("code", code.name());
	}

	/**
	 * Returns the reason why the keyset can not be created.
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
	 * Enumeration of error codes that identify the reason why a {@link KeysetLimitReachedException}
	 * was thrown.
	 */
	public enum ErrorCode {

		/**
		 * The namespace does not have the {@link KmsFeatures#KEYSETS_COUNT} feature in its plan,
		 * meaning that keysets can not be created under the current plan.
		 */
		NOT_ALLOWED("Keysets can not be created under the current plan"),

		/**
		 * The namespace has reached the maximum number of keysets defined by its
		 * {@link KmsFeatures#KEYSETS_COUNT} feature limit.
		 */
		LIMIT_REACHED("Maximum number of keysets has been reached");

		private final String message;

		ErrorCode(String message) {
			this.message = message;
		}
	}

}
