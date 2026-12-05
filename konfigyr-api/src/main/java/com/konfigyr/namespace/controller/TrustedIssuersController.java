package com.konfigyr.namespace.controller;

import com.konfigyr.entity.EntityId;
import com.konfigyr.hateoas.CollectionModel;
import com.konfigyr.hateoas.EntityModel;
import com.konfigyr.hateoas.PagedModel;
import com.konfigyr.namespace.*;
import com.konfigyr.namespace.preset.TrustedIssuerPreset;
import com.konfigyr.namespace.preset.TrustedIssuerPresets;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.security.TrustedIssuerClaims;
import com.konfigyr.security.oauth.RequiresScope;
import com.konfigyr.support.SearchQuery;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraints.Length;
import org.hibernate.validator.constraints.URL;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequiresScope(OAuthScope.READ_NAMESPACES)
@RequestMapping("/namespaces/{slug}/trusted-issuers")
class TrustedIssuersController {

	private final NamespaceManager namespaces;
	private final TrustedIssuerPresets presets;

	@GetMapping
	@PreAuthorize("isAdmin(#slug)")
	PagedModel<EntityModel<NamespaceTrustedIssuer>> find(
			@PathVariable @NonNull String slug,
			@RequestParam(required = false) @Nullable String term,
			@RequestParam(required = false) @Nullable Boolean active,
			@NonNull Pageable pageable
	) {
		final Namespace namespace = lookupNamespace(slug);
		final SearchQuery query = SearchQuery.builder()
				.term(term)
				.criteria(NamespaceTrustedIssuer.ACTIVE_CRITERIA, active)
				.pageable(pageable)
				.build();

		return Assemblers.trustedIssuer(namespace).assemble(
				namespaces.findTrustedIssuers(namespace, query)
		);
	}

	@GetMapping("{id}")
	@PreAuthorize("isAdmin(#slug)")
	EntityModel<NamespaceTrustedIssuer> get(@PathVariable @NonNull String slug, @PathVariable @NonNull EntityId id) {
		final Namespace namespace = lookupNamespace(slug);

		return Assemblers.trustedIssuer(namespace).assemble(
				namespaces.getTrustedIssuer(namespace, id)
						.orElseThrow(() -> new NamespaceTrustedIssuerNotFoundException(id))
		);
	}

	@PostMapping
	@PreAuthorize("isAdmin(#slug)")
	@ResponseStatus(HttpStatus.CREATED)
	@RequiresScope(OAuthScope.WRITE_NAMESPACES)
	EntityModel<NamespaceTrustedIssuer> create(
			@PathVariable @NonNull String slug,
			@Validated @RequestBody TrustedIssuerAttributes attributes
	) {
		final Namespace namespace = lookupNamespace(slug);

		return Assemblers.trustedIssuer(namespace).assemble(
				namespaces.createTrustedIssuer(namespace, attributes.toDefinition())
		);
	}

	@GetMapping("presets")
	@PreAuthorize("isAdmin(#slug)")
	CollectionModel<PresetDescriptor> presets(@PathVariable @NonNull String slug) {
		lookupNamespace(slug);

		return CollectionModel.of(presets.list().stream().map(PresetDescriptor::new).toList());
	}

	@GetMapping("presets/{preset}")
	@PreAuthorize("isAdmin(#slug)")
	EntityModel<PresetDescriptor> preset(@PathVariable @NonNull String slug, @PathVariable @NonNull String preset) {
		lookupNamespace(slug);

		return EntityModel.of(new PresetDescriptor(presets.get(preset)));
	}

	@PostMapping("presets/{preset}")
	@PreAuthorize("isAdmin(#slug)")
	@ResponseStatus(HttpStatus.CREATED)
	@RequiresScope(OAuthScope.WRITE_NAMESPACES)
	EntityModel<NamespaceTrustedIssuer> applyPreset(
			@PathVariable @NonNull String slug,
			@PathVariable @NonNull String preset,
			@Validated @RequestBody PresetAttributes attributes
	) {
		final Namespace namespace = lookupNamespace(slug);

		return Assemblers.trustedIssuer(namespace).assemble(
				presets.apply(namespace, preset, attributes.name(), attributes.inputs())
		);
	}

	@PutMapping("{id}")
	@PreAuthorize("isAdmin(#slug)")
	@RequiresScope(OAuthScope.WRITE_NAMESPACES)
	EntityModel<NamespaceTrustedIssuer> update(
			@PathVariable @NonNull String slug,
			@PathVariable @NonNull EntityId id,
			@Validated @RequestBody TrustedIssuerAttributes attributes
	) {
		final Namespace namespace = lookupNamespace(slug);

		return Assemblers.trustedIssuer(namespace).assemble(
				namespaces.updateTrustedIssuer(namespace, id, attributes.toDefinition())
		);
	}

	@DeleteMapping("{id}")
	@PreAuthorize("isAdmin(#slug)")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@RequiresScope(OAuthScope.WRITE_NAMESPACES)
	void delete(@PathVariable @NonNull String slug, @PathVariable @NonNull EntityId id) {
		final Namespace namespace = lookupNamespace(slug);
		namespaces.removeTrustedIssuer(namespace, id);
	}

	@NonNull
	private Namespace lookupNamespace(@NonNull String slug) {
		return namespaces.findBySlug(slug).orElseThrow(() -> new NamespaceNotFoundException(slug));
	}

	/**
	 * Matches any claim name that is not one of the {@link TrustedIssuerClaims#RESERVED_CLAIMS reserved claims}.
	 */
	static final String RESERVED_CLAIMS_PATTERN = "^(?!(iss|exp|nbf|iat)$).*$";
	static final String RESERVED_CLAIMS_MESSAGE = "must not be a reserved claim (iss, exp, nbf or iat)";

	record PresetAttributes(
			@NotBlank @Length(min = 3, max = 30) String name,
			@NotEmpty @Size(max = 10) Map<@NotBlank String, @NotBlank @Length(max = 255) String> inputs
	) {
	}

	record PresetDescriptor(String id, String label, Map<String, TrustedIssuerPreset.InputType> inputs) {

		PresetDescriptor(TrustedIssuerPreset preset) {
			this(preset.id(), preset.label(), preset.inputs());
		}

	}

	record TrustedIssuerAttributes(
			@NotBlank @Length(min = 3, max = 30) String name,
			@Nullable @Length(max = 255) String description,
			@NotBlank @URL String issuerUri,
			@Nullable @URL String jwksUri,
			@NotEmpty @Size(max = 10) List<@NotBlank String> allowedAudiences,
			@Nullable @Size(max = 20) Map<@NotBlank @Pattern(regexp = RESERVED_CLAIMS_PATTERN, message = RESERVED_CLAIMS_MESSAGE) String, @NotEmpty @Size(max = 20) Set<@NotBlank String>> customClaims,
			@Nullable @DurationMin(seconds = 1) @DurationMax(hours = 24) Duration maxTokenAge,
			@NotEmpty @Size(max = 9) Set<@NotNull SignatureAlgorithm> allowedAlgorithms
	) {

		NamespaceTrustedIssuerDefinition toDefinition() {
			return NamespaceTrustedIssuerDefinition.builder()
					.name(name())
					.description(description())
					.issuerUri(issuerUri())
					.jwksUri(jwksUri())
					.allowedAudiences(allowedAudiences())
					.customClaims(customClaims())
					.maxTokenAge(maxTokenAge())
					.allowedAlgorithms(allowedAlgorithms())
					.build();
		}

	}

}
