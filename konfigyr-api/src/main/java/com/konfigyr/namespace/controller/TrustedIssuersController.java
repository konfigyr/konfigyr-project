package com.konfigyr.namespace.controller;

import com.konfigyr.entity.EntityId;
import com.konfigyr.hateoas.CollectionModel;
import com.konfigyr.hateoas.EntityModel;
import com.konfigyr.hateoas.PagedModel;
import com.konfigyr.hateoas.RepresentationModelAssembler;
import com.konfigyr.namespace.*;
import com.konfigyr.namespace.preset.ConsentingTrustedIssuerPreset;
import com.konfigyr.namespace.preset.TrustedIssuerPreset;
import com.konfigyr.namespace.preset.TrustedIssuerPresets;
import com.konfigyr.security.ClaimConditionDefinition;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.security.oauth.RequiresScope;
import com.konfigyr.support.SearchQuery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraints.Length;
import org.hibernate.validator.constraints.URL;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.LinkedHashMap;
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
			@RequestParam(required = false) String term,
			@RequestParam(required = false) Boolean active,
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
	CollectionModel<EntityModel<PresetDescriptor>> presets(@PathVariable @NonNull String slug) {
		final Namespace namespace = lookupNamespace(slug);
		return presetAssembler(namespace).assemble(presets.list());
	}

	@GetMapping("presets/{preset}")
	@PreAuthorize("isAdmin(#slug)")
	EntityModel<PresetDescriptor> preset(@PathVariable @NonNull String slug, @PathVariable @NonNull String preset) {
		final Namespace namespace = lookupNamespace(slug);

		return presetAssembler(namespace).assemble(presets.get(preset));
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
				presets.apply(namespace, preset, attributes.name(), attributes.toInputValues())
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

	@NonNull
	static RepresentationModelAssembler<TrustedIssuerPreset, EntityModel<PresetDescriptor>> presetAssembler(Namespace namespace) {
		return preset -> {
			final EntityModel<PresetDescriptor> model = EntityModel.of(new PresetDescriptor(preset));

			if (preset instanceof ConsentingTrustedIssuerPreset<?, ?>) {
				model.add(Assemblers.linkBuilder(namespace)
						.path("trusted-issuers")
						.path("presets")
						.path(preset.id())
						.path("consent")
						.method(HttpMethod.POST)
						.rel("consent"));
			}

			return model;
		};
	}

	record PresetAttributes(
			@NotBlank @Length(min = 3, max = 30) String name,
			@NotEmpty @Size(max = 10) Map<@NotBlank String, @NotNull @Valid PresetInputAttributes> inputs
	) {

		Map<String, TrustedIssuerPreset.InputValue> toInputValues() {
			final Map<String, TrustedIssuerPreset.InputValue> values = new LinkedHashMap<>();
			inputs.forEach((name, input) -> values.put(name, input.toInputValue()));
			return values;
		}

	}

	record PresetInputAttributes(
			@NotBlank @Length(max = 255) String value,
			TrustedIssuerPreset.@Nullable ConditionType type
	) {

		TrustedIssuerPreset.InputValue toInputValue() {
			return new TrustedIssuerPreset.InputValue(
					value, type == null ? TrustedIssuerPreset.ConditionType.VALUE : type
			);
		}

	}

	record PresetDescriptor(String id, String label, List<TrustedIssuerPreset.Input> inputs) {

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
			@Nullable @Size(max = 20) List<@NotNull @Valid ClaimConditionDefinition> claimConditions,
			@Nullable @DurationMin(seconds = 1) @DurationMax(hours = 24) Duration maxTokenAge,
			@NotEmpty @Size(max = 9) Set<@NotNull SignatureAlgorithm> allowedAlgorithms,
			@Nullable Boolean active
	) {

		NamespaceTrustedIssuerDefinition toDefinition() {
			return NamespaceTrustedIssuerDefinition.builder()
					.name(name())
					.description(description())
					.issuerUri(issuerUri())
					.jwksUri(jwksUri())
					.allowedAudiences(allowedAudiences())
					.claimConditions(claimConditions())
					.maxTokenAge(maxTokenAge())
					.allowedAlgorithms(allowedAlgorithms())
					.active(active())
					.build();
		}

	}

}
