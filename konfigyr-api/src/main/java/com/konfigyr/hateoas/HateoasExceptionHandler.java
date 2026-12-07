package com.konfigyr.hateoas;

import com.konfigyr.security.access.AccessControlDecision;
import com.konfigyr.web.WebExceptionHandler;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.MethodParameter;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.jspecify.annotations.NonNull;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.AuthorizationServiceException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.ProviderNotFoundException;
import org.springframework.security.authorization.AuthorityAuthorizationDecision;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.web.authentication.rememberme.InvalidCookieException;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindException;
import org.springframework.validation.Errors;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.MethodValidationException;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.ValueInstantiationException;

import java.util.*;
import java.util.stream.Collectors;

@ControllerAdvice
class HateoasExceptionHandler extends ResponseEntityExceptionHandler implements WebExceptionHandler {

	@NonNull
	@Override
	@ExceptionHandler(Throwable.class)
	public ResponseEntity<@NonNull Object> handle(@NonNull WebRequest request, @NonNull Exception ex) {
		ResponseEntity<@NonNull Object> result;

		if (ex instanceof AuthenticationException authenticationException) {
			result = handleAuthenticationException(authenticationException, request);
		} else if (ex instanceof AccessDeniedException accessDeniedException) {
			result = handleAccessDeniedException(accessDeniedException, request);
		} else {
			try {
				result = handleException(ex, request);
			} catch (Exception ignored) {
				result = null;
			}
		}

		if (result == null && ex instanceof ErrorResponse errorResponse) {
			result = handleErrorResponse(errorResponse, request);
		}

		if (result == null) {
			result = handleInternalServerException(ex, HttpHeaders.EMPTY, request);
		}

		return result;
	}

	@ExceptionHandler(AuthenticationException.class)
	final ResponseEntity<@NonNull Object> handleAuthenticationException(
			@NonNull AuthenticationException ex, @NonNull WebRequest request
	) {
		final HttpHeaders headers = new HttpHeaders();

		return switch (ex) {
			case InternalAuthenticationServiceException exception -> handleInternalServerException(
					exception, headers, request
			);
			case ProviderNotFoundException exception -> handleInternalServerException(
					exception, headers, request
			);
			case InvalidCookieException exception -> handleInternalServerException(
					exception, headers, request
			);
			case InsufficientAuthenticationException exception -> handleException(
					exception, HttpStatus.FORBIDDEN, headers, request
			);
			default -> handleUnauthorizedException(ex, headers, request);
		};
	}

	@ExceptionHandler(AccessDeniedException.class)
	final ResponseEntity<@NonNull Object> handleAccessDeniedException(
			@NonNull AccessDeniedException ex, @NonNull WebRequest request
	) {
		return switch (ex) {
			case AuthorizationDeniedException exception -> handleAuthorizationDeniedException(
					exception, request
			);
			case AuthorizationServiceException exception -> handleInternalServerException(
					exception, HttpHeaders.EMPTY, request
			);
			default -> {
				final ProblemDetail body = createProblemDetail(ex, HttpStatus.FORBIDDEN, ex.getMessage(), null, null, request);
				yield handleExceptionInternal(ex, body, HttpHeaders.EMPTY, HttpStatus.FORBIDDEN, request);
			}
		};
	}

	final ResponseEntity<@NonNull Object> handleErrorResponse(
			@NonNull ErrorResponse errorResponse, @NonNull WebRequest request
	) {
		final ProblemDetail body = errorResponse.updateAndGetBody(getMessageSource(), LocaleContextHolder.getLocale());
		return createResponseEntity(body, errorResponse.getHeaders(), errorResponse.getStatusCode(), request);
	}

	protected ResponseEntity<@NonNull Object> handleUnauthorizedException(
			@NonNull AuthenticationException ex, @NonNull HttpHeaders headers, @NonNull WebRequest request
	) {
		final Map<String, String> parameters = new LinkedHashMap<>();

		if (ex instanceof OAuth2AuthenticationException oauth) {
			final OAuth2Error error = oauth.getError();

			if (StringUtils.hasText(error.getErrorCode())) {
				parameters.put(OAuth2ParameterNames.ERROR, error.getErrorCode());
			}
			if (StringUtils.hasText(error.getDescription())) {
				parameters.put(OAuth2ParameterNames.ERROR_DESCRIPTION, error.getDescription());
			}
			if (StringUtils.hasText(error.getUri())) {
				parameters.put(OAuth2ParameterNames.ERROR_URI, error.getUri());
			}
		}

		if (request instanceof ServletWebRequest servletWebRequest) {
			parameters.put("resource_metadata", ServletUriComponentsBuilder.fromContextPath(servletWebRequest.getRequest())
					.path("/.well-known/oauth-protected-resource")
					.toUriString());
		}

		headers.add(HttpHeaders.WWW_AUTHENTICATE, createBearerChallenge(parameters));
		return handleException(ex, HttpStatus.UNAUTHORIZED, headers, request);
	}

	protected ResponseEntity<@NonNull Object> handleAuthorizationDeniedException(
			@NonNull AuthorizationDeniedException ex, @NonNull WebRequest request
	) {
		final AuthorizationResult result = ex.getAuthorizationResult();

		if (result == null) {
			final ProblemDetail body = createProblemDetail(ex, HttpStatus.FORBIDDEN, ex.getMessage(), null, null, request);
			return createResponseEntity(body, HttpHeaders.EMPTY, HttpStatus.FORBIDDEN, request);
		}

		final ErrorResponse response = switch (result) {
			case AuthorityAuthorizationDecision decision -> ErrorResponse.builder(ex, HttpStatus.FORBIDDEN, ex.getMessage())
					.detailMessageCode(ErrorResponse.getDefaultDetailMessageCode(result.getClass(), null))
					.detailMessageArguments(authoritiesToString(decision.getAuthorities()))
					.build(getMessageSource(), LocaleContextHolder.getLocale());

			case AccessControlDecision decision -> ErrorResponse.builder(ex, HttpStatus.FORBIDDEN, ex.getMessage())
					.detailMessageCode(ErrorResponse.getDefaultDetailMessageCode(result.getClass(), null))
					.detailMessageArguments(decision.getPermissions())
					.build(getMessageSource(), LocaleContextHolder.getLocale());

			default -> ErrorResponse.builder(ex, HttpStatus.FORBIDDEN, ex.getMessage())
					.build(getMessageSource(), LocaleContextHolder.getLocale());
		};

		return handleExceptionInternal(ex, response.getBody(), HttpHeaders.EMPTY, HttpStatus.FORBIDDEN, request);
	}

	@Override
	protected ResponseEntity<@NonNull Object> handleMissingServletRequestParameter(
			@NonNull MissingServletRequestParameterException ex, @NonNull HttpHeaders headers,
			@NonNull HttpStatusCode status, @NonNull WebRequest request
	) {
		final ProblemDetail body = ex.updateAndGetBody(getMessageSource(), LocaleContextHolder.getLocale());
		body.setProperty("errors", List.of(ValidationError.parameter(
				ex.getParameterName(),
				ex.getLocalizedMessage()
		)));

		return handleExceptionInternal(ex, body, headers, status, request);
	}

	@Override
	protected ResponseEntity<@NonNull Object> handleHttpMessageNotReadable(
			@NonNull HttpMessageNotReadableException ex, @NonNull HttpHeaders headers,
			@NonNull HttpStatusCode status, @NonNull WebRequest request
	) {
		if (ex.getCause() instanceof ValueInstantiationException cause
				&& cause.getCause() instanceof IllegalArgumentException invalid) {
			final String pointer = pointer(cause.getPath());

			if (!pointer.isEmpty()) {
				final ProblemDetail body = createProblemDetail(ex, HttpStatus.BAD_REQUEST, "Failed to read request",
						null, null, request);
				body.setProperty("errors", List.of(ValidationError.pointer(pointer, invalid.getMessage())));

				return handleExceptionInternal(ex, body, headers, HttpStatus.BAD_REQUEST, request);
			}
		}

		return super.handleHttpMessageNotReadable(ex, headers, status, request);
	}

	@ExceptionHandler(BindException.class)
	final ResponseEntity<@NonNull Object> handleBindException(@NonNull BindException ex, @NonNull WebRequest request) {
		final ProblemDetail body = ErrorResponse.create(ex, HttpStatus.BAD_REQUEST, ex.getMessage())
				.updateAndGetBody(getMessageSource(), LocaleContextHolder.getLocale());

		return handleErrors(body, ex.getBindingResult(), HttpHeaders.EMPTY, request);
	}

	@Override
	protected ResponseEntity<@NonNull Object> handleMethodArgumentNotValid(
			@NonNull MethodArgumentNotValidException ex, @NonNull HttpHeaders headers,
			@NonNull HttpStatusCode status, @NonNull WebRequest request
	) {
		final ProblemDetail body = ex.updateAndGetBody(getMessageSource(), LocaleContextHolder.getLocale());
		return handleErrors(body, ex.getBindingResult(), headers, request);
	}

	protected ResponseEntity<@NonNull Object> handleErrors(
			@NonNull ProblemDetail body, @NonNull Errors errors,
			@NonNull HttpHeaders headers, @NonNull WebRequest request
	) {
		final Locale locale = LocaleContextHolder.getLocale();
		final List<ValidationError> validationErrors = new ArrayList<>();

		for (FieldError error : errors.getFieldErrors()) {
			validationErrors.add(ValidationError.pointer(error.getField(), messageFor(error, locale)));
		}

		body.setProperty("errors", Collections.unmodifiableList(validationErrors));
		return createResponseEntity(body, headers, HttpStatus.BAD_REQUEST, request);
	}

	@Override
	protected ResponseEntity<@NonNull Object> handleHandlerMethodValidationException(
			@NonNull HandlerMethodValidationException ex, @NonNull HttpHeaders headers,
			@NonNull HttpStatusCode status, @NonNull WebRequest request
	) {
		final ProblemDetail body = createProblemDetail(ex, HttpStatus.BAD_REQUEST, "Validation failed",
				ex.getDetailMessageCode(), ex.getDetailMessageArguments(), request);
		return handleMethodValidationResult(body, ex.getParameterValidationResults(), headers, request);
	}

	@Override
	protected ResponseEntity<@NonNull Object> handleMethodValidationException(
			@NonNull MethodValidationException ex, @NonNull HttpHeaders headers,
			@NonNull HttpStatus status, @NonNull WebRequest request
	) {
		final ProblemDetail body = createProblemDetail(ex, HttpStatus.BAD_REQUEST, "Validation failed", null, null, request);
		return handleMethodValidationResult(body, ex.getParameterValidationResults(), headers, request);
	}

	protected ResponseEntity<@NonNull Object> handleMethodValidationResult(
			@NonNull ProblemDetail body, @NonNull Iterable<ParameterValidationResult> results,
			@NonNull HttpHeaders headers, @NonNull WebRequest request
	) {
		final Locale locale = LocaleContextHolder.getLocale();
		final List<ValidationError> errors = new ArrayList<>();

		for (ParameterValidationResult result : results) {
			final MethodParameter parameter = result.getMethodParameter();

			for (MessageSourceResolvable resolvable : result.getResolvableErrors()) {
				final ValidationError error;

				if (parameter.hasParameterAnnotation(RequestHeader.class)) {
					error = ValidationError.header(parameter.getParameterName(), messageFor(resolvable, locale));
				} else if (parameter.hasParameterAnnotation(RequestParam.class)) {
					error = ValidationError.parameter(parameter.getParameterName(), messageFor(resolvable, locale));
				} else {
					error = ValidationError.pointer(parameter.getParameterName(), messageFor(resolvable, locale));
				}

				errors.add(error);
			}
		}

		body.setProperty("errors", errors);
		return createResponseEntity(body, headers, HttpStatus.BAD_REQUEST, request);
	}

	protected ResponseEntity<@NonNull Object> handleInternalServerException(
			@NonNull Exception ex, @NonNull HttpHeaders headers, @NonNull WebRequest request
	) {
		final ProblemDetail body = ErrorResponse.builder(ex, HttpStatus.INTERNAL_SERVER_ERROR, ex.getMessage())
				.typeMessageCode("problemDetail.type.com.konfigyr.InternalServerError")
				.titleMessageCode("problemDetail.title.com.konfigyr.InternalServerError")
				.detailMessageCode("problemDetail.com.konfigyr.InternalServerError")
				.build()
				.updateAndGetBody(getMessageSource(), LocaleContextHolder.getLocale());

		return handleExceptionInternal(ex, body, headers, HttpStatus.INTERNAL_SERVER_ERROR, request);
	}

	protected ResponseEntity<@NonNull Object> handleException(
			@NonNull Exception ex, @NonNull HttpStatusCode statusCode,
			@NonNull HttpHeaders headers, @NonNull WebRequest request
	) {
		final ProblemDetail body = createProblemDetail(ex, statusCode, ex.getMessage(), null, null, request);
		return handleExceptionInternal(ex, body, headers, statusCode, request);
	}

	private String messageFor(@NonNull MessageSourceResolvable resolvable, @NonNull Locale locale) {
		if (getMessageSource() == null) {
			return resolvable.getDefaultMessage();
		}
		return getMessageSource().getMessage(resolvable, locale);
	}

	private static String pointer(@NonNull List<JacksonException.Reference> path) {
		final StringBuilder pointer = new StringBuilder();

		for (JacksonException.Reference reference : path) {
			if (reference.getIndex() >= 0) {
				pointer.append('[').append(reference.getIndex()).append(']');
			} else if (reference.getPropertyName() != null) {
				if (!pointer.isEmpty()) {
					pointer.append('.');
				}
				pointer.append(reference.getPropertyName());
			}
		}

		return pointer.toString();
	}

	protected static String authoritiesToString(Collection<? extends GrantedAuthority> authorities) {
		return authorities.stream().map(GrantedAuthority::getAuthority).collect(Collectors.joining(" "));
	}

	private static String createBearerChallenge(Map<String, String> parameters) {
		if (parameters.isEmpty()) {
			return "Bearer";
		}

		return parameters.entrySet().stream()
				.map(entry -> entry.getKey() + "=\"" + entry.getValue() + "\"")
				.collect(Collectors.joining(", ", "Bearer ", ""));
	}

}
