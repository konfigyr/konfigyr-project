package com.konfigyr.namespace;

import lombok.Getter;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when a {@link Service} can not be created because of the
 * {@link NamespaceFeatures#SERVICES_COUNT} feature of the {@link Namespace}.
 * <p>
 * This exception carries an {@link ErrorCode} that identifies the reason why the
 * {@link Service} could not be created.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see ErrorCode
 **/
@Getter
public class ServiceLimitReachedException extends NamespaceException {

	@Serial
	private static final long serialVersionUID = 2871940385269701834L;

	private final ErrorCode code;

	/**
	 * Create new instance for the {@link ErrorCode} and the {@link Namespace} that
	 * can not create a new {@link Service}.
	 *
	 * @param code the reason why the service can not be created
	 * @param namespace the namespace slug
	 */
	public ServiceLimitReachedException(@NonNull ErrorCode code, @NonNull String namespace) {
		super(HttpStatus.BAD_REQUEST, code.message + ": " + namespace);
		this.code = code;
		getBody().setProperty("code", code.name());
	}

	@NonNull
	@Override
	public String getDetailMessageCode() {
		return "problemDetail." + getClass().getName() + "." + code.name();
	}

	@NonNull
	@Override
	public String getTitleMessageCode() {
		return "problemDetail.title." + getClass().getName() + "." + code.name();
	}

	/**
	 * Enumeration of error codes that identify the reason why a {@link ServiceLimitReachedException}
	 * was thrown.
	 */
	public enum ErrorCode {

		/**
		 * The namespace does not have the {@link NamespaceFeatures#SERVICES_COUNT} feature
		 * in its plan, meaning that services can not be created under the current plan.
		 */
		NOT_ALLOWED("Services can not be created under the current plan"),

		/**
		 * The namespace has reached the maximum number of services defined by its
		 * {@link NamespaceFeatures#SERVICES_COUNT} feature limit.
		 */
		LIMIT_REACHED("Maximum number of services has been reached");

		private final String message;

		ErrorCode(String message) {
			this.message = message;
		}
	}

}
