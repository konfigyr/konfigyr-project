package com.konfigyr.namespace.controller;

import com.konfigyr.entity.EntityId;
import com.konfigyr.namespace.*;
import com.konfigyr.namespace.preset.ConsentingTrustedIssuerPreset;
import com.konfigyr.namespace.preset.TrustedIssuerConsent;
import com.konfigyr.namespace.preset.TrustedIssuerPresetConsentException;
import com.konfigyr.namespace.preset.TrustedIssuerPresetNotFoundException;
import com.konfigyr.namespace.preset.TrustedIssuerPresets;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.security.access.AccessService;
import com.konfigyr.security.oauth.RequiresScope;
import com.konfigyr.token.TokenStore;
import com.konfigyr.token.TokenStoreException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.validator.constraints.Length;
import org.jspecify.annotations.NonNull;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

/**
 * Runs the consent flow of a {@link ConsentingTrustedIssuerPreset}.
 * <p>
 * The flow is started by a namespace administrator. The consent is stored as a single use token that expires
 * after 10 minutes, and its key is the state that the provider sends back. The state is redeemed only after
 * the caller is verified, so a leaked state can't be used up by another account. The state is redeemed in the
 * same transaction that creates the issuer, so a failed attempt keeps the state usable. The provider redirects to a fixed
 * console page, so the endpoint that completes the flow has no namespace in its path. The namespace is read
 * from the stored consent.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequiresScope(OAuthScope.WRITE_NAMESPACES)
class ConsentingTrustedIssuerController {

	static final Duration EXPIRY = Duration.ofMinutes(10);

	private final NamespaceManager namespaces;
	private final TrustedIssuerPresets presets;
	private final TokenStore tokens;
	private final AccessService access;
	private final JsonMapper mapper;

	@PreAuthorize("isAdmin(#slug)")
	@PostMapping("/namespaces/{slug}/trusted-issuers/presets/{preset}/consent")
	ConsentStarted start(
			@PathVariable @NonNull String slug,
			@PathVariable @NonNull String preset,
			@Validated @RequestBody StartAttributes attributes
	) {
		final ConsentingTrustedIssuerPreset<?, ?> consenting = lookupPreset(preset);
		final Namespace namespace = namespaces.findBySlug(slug).orElseThrow(() -> new NamespaceNotFoundException(slug));
		final EntityId account = lookupAccount();

		return new ConsentStarted(start(consenting, namespace, account, attributes.name()));
	}

	@ResponseStatus(HttpStatus.CREATED)
	@PostMapping("/trusted-issuers/presets/{preset}/consent")
	@Transactional(label = "trusted-issuer-consent.complete")
	ConsentCompleted complete(
			@NonNull Authentication authentication,
			@PathVariable @NonNull String preset,
			@Validated @RequestBody CompleteAttributes attributes
	) {
		final ConsentingTrustedIssuerPreset<?, ?> consenting = lookupPreset(preset);
		final EntityId account = lookupAccount();

		return complete(consenting, authentication, account, attributes);
	}

	private <C extends TrustedIssuerConsent> URI start(
			ConsentingTrustedIssuerPreset<C, ?> preset,
			Namespace namespace,
			EntityId account,
			String name
	) {
		final C consent = preset.prepare(namespace, account, name);
		final String state = tokens.issue(builder -> builder
				.type(tokenType(preset))
				.value(consent)
				.expiry(EXPIRY)
		);

		log.info("Started the {} trusted issuer consent for namespace {} by account {}",
				preset.id(), namespace.id(), account);

		return preset.start(consent, state);
	}

	private <C extends TrustedIssuerConsent, P> ConsentCompleted complete(
			ConsentingTrustedIssuerPreset<C, P> preset,
			Authentication authentication,
			EntityId account,
			CompleteAttributes attributes
	) {
		final C consent = lookupConsent(preset, attributes.state());

		final Namespace namespace = namespaces.findById(consent.namespace())
				.orElseThrow(() -> new NamespaceNotFoundException(consent.namespace()));

		if (!consent.account().equals(account)) {
			log.warn("Rejected the {} trusted issuer consent for namespace {} completed by account {} instead of {}",
					preset.id(), namespace.id(), account, consent.account());
			throw new TrustedIssuerPresetConsentException(preset, "it was started by a different account");
		}

		final AuthorizationResult result = access.hasAccess(authentication, namespace.slug(), NamespaceRole.ADMIN);

		if (result == null || !result.isGranted()) {
			throw new AccessDeniedException("Only namespace administrators can complete the trusted issuer consent");
		}

		try {
			tokens.redeem(tokenType(preset), attributes.state());
		} catch (TokenStoreException ex) {
			throw new TrustedIssuerPresetConsentException(preset, "state is invalid, expired or already used", ex);
		}

		final NamespaceTrustedIssuerDefinition definition = preset.complete(consent,
				parameters(preset, attributes.parameters()));

		final NamespaceTrustedIssuer issuer = namespaces.createTrustedIssuer(namespace, definition);

		log.info("Created trusted issuer {} in namespace {} from the {} preset consent",
				issuer.id(), namespace.id(), preset.id());

		return new ConsentCompleted(namespace.slug(), issuer);
	}

	@SuppressWarnings("unchecked")
	private <C extends TrustedIssuerConsent> C lookupConsent(ConsentingTrustedIssuerPreset<C, ?> preset, String state) {
		final Object payload;

		try {
			payload = tokens.peek(tokenType(preset), state).orElse(null);
		} catch (TokenStoreException ex) {
			throw new TrustedIssuerPresetConsentException(preset, "state is invalid, expired or already used", ex);
		}

		final Class<?> type = resolveGeneric(preset, 0);

		if (!type.isInstance(payload)) {
			throw new TrustedIssuerPresetConsentException(preset, "state is invalid, expired or already used");
		}

		return (C) payload;
	}

	@SuppressWarnings("unchecked")
	private <P> P parameters(ConsentingTrustedIssuerPreset<?, P> preset, Map<String, String> parameters) {
		final Class<?> type = resolveGeneric(preset, 1);

		try {
			return (P) mapper.convertValue(parameters, type);
		} catch (JacksonException ex) {
			throw new TrustedIssuerPresetConsentException(preset, "parameters are not valid", ex);
		}
	}

	private static Class<?> resolveGeneric(ConsentingTrustedIssuerPreset<?, ?> preset, int index) {
		final Class<?> type = ResolvableType.forClass(preset.getClass())
				.as(ConsentingTrustedIssuerPreset.class)
				.resolveGeneric(index);

		if (type == null) {
			throw new IllegalStateException("Could not resolve the consent types of the preset: " + preset.id());
		}

		return type;
	}

	private ConsentingTrustedIssuerPreset<?, ?> lookupPreset(String id) {
		if (presets.get(id) instanceof ConsentingTrustedIssuerPreset<?, ?> preset) {
			return preset;
		}
		throw new TrustedIssuerPresetNotFoundException(id);
	}

	private static EntityId lookupAccount() {
		return NamespaceController.retrieveAccountIdentifier().orElseThrow(
				() -> new AccessDeniedException("Only user accounts can run the trusted issuer consent")
		);
	}

	private static String tokenType(ConsentingTrustedIssuerPreset<?, ?> preset) {
		return "trusted-issuer-consent:" + preset.id();
	}

	record StartAttributes(@NotBlank @Length(min = 3, max = 30) String name) {
	}

	record ConsentStarted(URI consentUri) {
	}

	record CompleteAttributes(
			@NotBlank @Length(max = 4096) String state,
			@NotNull @Size(max = 20) Map<@NotBlank @Length(max = 64) String, @NotNull @Length(max = 1024) String> parameters
	) {
	}

	record ConsentCompleted(String namespace, NamespaceTrustedIssuer issuer) {
	}

}
