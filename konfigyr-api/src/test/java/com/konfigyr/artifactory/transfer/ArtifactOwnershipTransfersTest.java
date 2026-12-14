package com.konfigyr.artifactory.transfer;

import com.konfigyr.artifactory.ArtifactLimitReachedException;
import com.konfigyr.artifactory.ArtifactoryEvent;
import com.konfigyr.artifactory.ArtifactoryFeatures;
import com.konfigyr.artifactory.Owner;
import com.konfigyr.artifactory.Owners;
import com.konfigyr.artifactory.ownership.GroupIdNotVerifiedException;
import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.FeatureValue;
import com.konfigyr.support.SearchQuery;
import com.konfigyr.test.AbstractIntegrationTest;
import org.assertj.core.api.OptionalAssert;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.modulith.test.AssertablePublishedEvents;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import static com.konfigyr.data.tables.ArtifactOwnershipTransfers.ARTIFACT_OWNERSHIP_TRANSFERS;
import static com.konfigyr.data.tables.Artifacts.ARTIFACTS;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.doReturn;

class ArtifactOwnershipTransfersTest extends AbstractIntegrationTest {

	@Autowired
	ArtifactOwnershipTransfers transfers;

	@Autowired
	DSLContext context;

	@Test
	@Transactional
	@DisplayName("should request and accept a transfer, moving ownership of the affected artifact")
	void shouldRequestAndAcceptTransfer(AssertablePublishedEvents events) {
		final var to = Owners.konfigyr();
		final var from = Owners.johnDoe();
		final var groupId = "com.konfigyr";

		final var pending = transfers.request(to, groupId, from);
		assertThat(pending)
				.satisfies(it -> assertThat(it.id()).isNotNull())
				.satisfies(it -> assertThat(it.requestedAt()).isNotNull())
				.returns(groupId, ArtifactOwnershipTransfer::groupId)
				.returns(from, ArtifactOwnershipTransfer::from)
				.returns(to, ArtifactOwnershipTransfer::to)
				.returns(TransferState.PENDING, ArtifactOwnershipTransfer::state)
				.returns(null, ArtifactOwnershipTransfer::resolvedAt);

		assertThat(context.select(ARTIFACTS.NAMESPACE_ID).from(ARTIFACTS)
				.where(ARTIFACTS.GROUP_ID.eq(groupId), ARTIFACTS.ARTIFACT_ID.eq("reclaimed-artifact"))
				.fetchOne(ARTIFACTS.NAMESPACE_ID))
				.as("artifact should still be owned by the original namespace before accepting")
				.isEqualTo(from.id().get());

		final var accepted = transfers.accept(pending);
		assertThat(accepted)
				.returns(pending.id(), ArtifactOwnershipTransfer::id)
				.returns(TransferState.ACCEPTED, ArtifactOwnershipTransfer::state)
				.satisfies(it -> assertThat(it.resolvedAt()).isNotNull());

		assertThat(context.select(ARTIFACTS.NAMESPACE_ID).from(ARTIFACTS)
				.where(ARTIFACTS.GROUP_ID.eq(groupId), ARTIFACTS.ARTIFACT_ID.eq("reclaimed-artifact"))
				.fetchOne(ARTIFACTS.NAMESPACE_ID))
				.as("artifact ownership should have moved to the new claimant")
				.isEqualTo(to.id().get());

		events.assertThat()
				.contains(ArtifactoryEvent.OwnershipTransferRequested.class)
				.matchingValue(ArtifactoryEvent.OwnershipTransferRequested::groupId, groupId)
				.matchingValue(ArtifactoryEvent.OwnershipTransferRequested::from, from)
				.matchingValue(ArtifactoryEvent.OwnershipTransferRequested::to, to);

		events.assertThat()
				.contains(com.konfigyr.artifactory.ArtifactoryEvent.OwnershipTransferAccepted.class)
				.matchingValue(ArtifactoryEvent.OwnershipTransferAccepted::groupId, groupId)
				.matchingValue(ArtifactoryEvent.OwnershipTransferAccepted::from, from)
				.matchingValue(ArtifactoryEvent.OwnershipTransferAccepted::to, to);
	}

	@Test
	@DisplayName("should fail to request a transfer when the requester has no active claim covering the groupId")
	void shouldRejectRequestWhenRequesterHasNoActiveClaim() {
		final var from = Owners.konfigyr();
		final var groupId = "com.konfigyr";

		assertThatExceptionOfType(GroupIdNotVerifiedException.class)
				.isThrownBy(() -> transfers.request(Owners.johnDoe(), groupId, from))
				.returns(groupId, GroupIdNotVerifiedException::getGroupId)
				.returns(Owners.johnDoe(), GroupIdNotVerifiedException::getOwner);
	}

	@Test
	@DisplayName("should fail to request a transfer when the current owner has no artifacts under the groupId")
	void shouldRejectRequestWhenFromOwnerHasNoArtifacts() {
		final var from = new Owner(EntityId.from(999L), "ghost-namespace");
		final var groupId = "com.konfigyr";

		assertThatExceptionOfType(NoArtifactsToTransferException.class)
				.isThrownBy(() -> transfers.request(Owners.konfigyr(), groupId, from))
				.returns(groupId, NoArtifactsToTransferException::getGroupId)
				.returns(from, NoArtifactsToTransferException::getFrom);
	}

	@Test
	@Transactional
	@DisplayName("should fail to request a duplicate pending transfer for the same groupId, from and to")
	void shouldRejectDuplicatePendingRequest() {
		final var to = Owners.konfigyr();
		final var from = Owners.johnDoe();
		final var groupId = "com.konfigyr";

		assertThatNoException().isThrownBy(() -> transfers.request(to, groupId, from));

		assertThatExceptionOfType(ArtifactOwnershipTransferAlreadyRequestedException.class)
				.isThrownBy(() -> transfers.request(to, groupId, from))
				.returns(groupId, ArtifactOwnershipTransferAlreadyRequestedException::getGroupId)
				.returns(from, ArtifactOwnershipTransferAlreadyRequestedException::getFrom)
				.returns(to, ArtifactOwnershipTransferAlreadyRequestedException::getTo);
	}

	@Test
	@DisplayName("should fail to accept a transfer that is already resolved")
	void shouldRejectAcceptingAlreadyResolvedTransfer() {
		final var accepted = transferFor(Owners.konfigyr(), 2);

		assertThatExceptionOfType(IllegalStateException.class)
				.isThrownBy(() -> transfers.accept(accepted));
	}

	@Test
	@Transactional
	@DisplayName("should reject a pending transfer")
	void shouldRejectPendingTransfer(AssertablePublishedEvents events) {
		final var pending = transferFor(Owners.ebf(), 1);

		assertThat(transfers.reject(pending))
				.returns(pending.id(), ArtifactOwnershipTransfer::id)
				.returns(TransferState.REJECTED, ArtifactOwnershipTransfer::state)
				.satisfies(it -> assertThat(it.resolvedAt()).isNotNull());

		events.assertThat()
				.contains(ArtifactoryEvent.OwnershipTransferRejected.class)
				.matchingValue(ArtifactoryEvent.OwnershipTransferRejected::groupId, pending.groupId())
				.matchingValue(ArtifactoryEvent.OwnershipTransferRejected::from, pending.from())
				.matchingValue(ArtifactoryEvent.OwnershipTransferRejected::to, pending.to());
	}

	@Test
	@Transactional
	@DisplayName("should cancel a pending transfer")
	void shouldCancelPendingTransfer(AssertablePublishedEvents events) {
		final var pending = transferFor(Owners.ebf(), 1);

		assertThat(transfers.cancel(pending))
				.returns(pending.id(), ArtifactOwnershipTransfer::id)
				.returns(TransferState.CANCELLED, ArtifactOwnershipTransfer::state)
				.satisfies(it -> assertThat(it.resolvedAt()).isNotNull());

		events.assertThat()
				.contains(ArtifactoryEvent.OwnershipTransferCancelled.class)
				.matchingValue(ArtifactoryEvent.OwnershipTransferCancelled::groupId, pending.groupId())
				.matchingValue(ArtifactoryEvent.OwnershipTransferCancelled::from, pending.from())
				.matchingValue(ArtifactoryEvent.OwnershipTransferCancelled::to, pending.to());
	}

	@Test
	@Transactional
	@DisplayName("should only move artifacts owned by the requested 'from' namespace, leaving other owners untouched")
	void shouldOnlyMoveArtifactsOwnedByRequestedFromNamespace() {
		final var groupId = "com.konfigyr";
		final var to = Owners.konfigyr();
		final var from = Owners.johnDoe();
		final var uninvolved = Owners.ebf();

		final var pending = transfers.request(to, groupId, from);
		transfers.accept(pending);

		assertThat(context.select(ARTIFACTS.NAMESPACE_ID).from(ARTIFACTS)
				.where(ARTIFACTS.GROUP_ID.eq(groupId), ARTIFACTS.ARTIFACT_ID.eq("reclaimed-artifact"))
				.fetchOne(ARTIFACTS.NAMESPACE_ID))
				.as("the requested 'from' namespace's artifact should have moved")
				.isEqualTo(to.id().get());

		assertThat(context.select(ARTIFACTS.NAMESPACE_ID).from(ARTIFACTS)
				.where(ARTIFACTS.GROUP_ID.eq(groupId), ARTIFACTS.ARTIFACT_ID.eq("ebf-artifact"))
				.fetchOne(ARTIFACTS.NAMESPACE_ID))
				.as("a third, uninvolved namespace's artifact under the same groupId must be untouched")
				.isEqualTo(uninvolved.id().get());
	}

	@Test
	@DisplayName("should find incoming transfer requests for the current owner")
	void shouldFindIncomingTransfers() {
		assertThat(transfers.findIncoming(Owners.konfigyr(), SearchQuery.of(Pageable.ofSize(10))).stream())
				.extracting(ArtifactOwnershipTransfer::id)
				.containsExactlyInAnyOrder(EntityId.from(1), EntityId.from(3));
	}

	@Test
	@DisplayName("should find outgoing transfer requests for the requesting namespace")
	void shouldFindOutgoingTransfers() {
		assertThat(transfers.findOutgoing(Owners.ebf(), SearchQuery.of(Pageable.ofSize(10))).stream())
				.extracting(ArtifactOwnershipTransfer::id)
				.containsExactlyInAnyOrder(EntityId.from(1), EntityId.from(4));
	}

	@Test
	@DisplayName("should find a transfer request by id when visible to either party")
	void shouldFindTransferByIdForEitherParty() {
		assertTransfer(Owners.johnDoe(), 2).isPresent();
		assertTransfer(Owners.konfigyr(), 2).isPresent();
	}

	@Test
	@DisplayName("should not find a transfer request by id for an uninvolved namespace")
	void shouldNotFindTransferByIdForUninvolvedNamespace() {
		assertTransfer(Owners.ebf(), 2).isEmpty();
	}

	OptionalAssert<ArtifactOwnershipTransfer> assertTransfer(Owner owner, long id) {
		return assertThat(transfers.findById(owner, EntityId.from(id)));
	}

	ArtifactOwnershipTransfer transferFor(Owner owner, long id) {
		return assertTransfer(owner, id)
				.as("Artifact ownership transfer with identifier %s must be accessible to %s", id, owner.slug())
				.isPresent()
				.get()
				.actual();
	}

	@Test
	@Transactional
	@DisplayName("should fail to accept a transfer when the private artifacts would exceed the limit of the receiving namespace")
	void shouldFailToAcceptTransferOverPrivateArtifactLimit(AssertablePublishedEvents events) {
		final var to = Owners.konfigyr();
		final var from = Owners.johnDoe();
		final var groupId = "com.konfigyr";

		final var pending = transfers.request(to, groupId, from);

		limitPrivateArtifacts(to, 1);

		assertThatExceptionOfType(ArtifactLimitReachedException.class)
				.isThrownBy(() -> transfers.accept(pending))
				.returns(ArtifactLimitReachedException.ErrorCode.TRANSFER_LIMIT_REACHED, ArtifactLimitReachedException::getCode);

		assertThat(context.select(ARTIFACTS.NAMESPACE_ID).from(ARTIFACTS)
				.where(ARTIFACTS.GROUP_ID.eq(groupId), ARTIFACTS.ARTIFACT_ID.eq("reclaimed-artifact"))
				.fetchOne(ARTIFACTS.NAMESPACE_ID))
				.as("the artifact must stay with the original namespace")
				.isEqualTo(from.id().get());

		assertThat(context.select(ARTIFACT_OWNERSHIP_TRANSFERS.STATE).from(ARTIFACT_OWNERSHIP_TRANSFERS)
				.where(ARTIFACT_OWNERSHIP_TRANSFERS.ID.eq(pending.id().get()))
				.fetchOne(ARTIFACT_OWNERSHIP_TRANSFERS.STATE))
				.as("the transfer must stay pending")
				.isEqualTo(TransferState.PENDING.name());

		assertThat(events.ofType(ArtifactoryEvent.OwnershipTransferAccepted.class)).isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should accept a transfer when the private artifacts fit into the limit of the receiving namespace")
	void shouldAcceptTransferWithinPrivateArtifactLimit() {
		final var to = Owners.konfigyr();
		final var from = Owners.johnDoe();

		limitPrivateArtifacts(to, 2);

		final var accepted = transfers.accept(transfers.request(to, "com.konfigyr", from));

		assertThat(accepted.state()).isEqualTo(TransferState.ACCEPTED);
	}

	@Test
	@Transactional
	@DisplayName("should accept a transfer of public artifacts only for a receiving namespace without a private artifact value")
	void shouldAcceptPublicOnlyTransferWithoutPrivateArtifactValue() {
		final var to = Owners.konfigyr();
		final var from = Owners.johnDoe();

		context.update(ARTIFACTS)
				.set(ARTIFACTS.VISIBILITY, "PUBLIC")
				.where(ARTIFACTS.GROUP_ID.eq("com.konfigyr"), ARTIFACTS.NAMESPACE_ID.eq(from.id().get()))
				.execute();

		doReturn(Optional.empty()).when(features).get(to.slug(), ArtifactoryFeatures.PRIVATE_ARTIFACTS_COUNT);

		final var accepted = transfers.accept(transfers.request(to, "com.konfigyr", from));

		assertThat(accepted.state()).isEqualTo(TransferState.ACCEPTED);
	}

	private void limitPrivateArtifacts(Owner owner, int limit) {
		doReturn(Optional.of(FeatureValue.limited(limit))).when(features)
				.get(owner.slug(), ArtifactoryFeatures.PRIVATE_ARTIFACTS_COUNT);
	}

	@Test
	@Transactional
	@DisplayName("should report the invalid state of a resolved transfer before checking the private artifact limit")
	void shouldReportInvalidStateBeforePrivateArtifactLimit() {
		final var to = Owners.konfigyr();
		final var from = Owners.johnDoe();

		final var pending = transfers.request(to, "com.konfigyr", from);
		final var rejected = transfers.reject(pending);

		limitPrivateArtifacts(to, 1);

		assertThatIllegalStateException().isThrownBy(() -> transfers.accept(rejected));
	}

	@Test
	@Transactional
	@DisplayName("should fail to accept a transfer when the receiving namespace has no private artifact value")
	void shouldFailToAcceptTransferWithoutPrivateArtifactValue() {
		final var to = Owners.konfigyr();

		final var pending = transfers.request(to, "com.konfigyr", Owners.johnDoe());

		doReturn(Optional.empty()).when(features).get(to.slug(), ArtifactoryFeatures.PRIVATE_ARTIFACTS_COUNT);

		assertThatExceptionOfType(ArtifactLimitReachedException.class)
				.isThrownBy(() -> transfers.accept(pending))
				.returns(ArtifactLimitReachedException.ErrorCode.TRANSFER_NOT_ALLOWED, ArtifactLimitReachedException::getCode);
	}

	@Test
	@Transactional
	@DisplayName("should fail to request a transfer when the private artifacts exceed the limit of the receiving namespace")
	void shouldFailToRequestTransferOverPrivateArtifactLimit(AssertablePublishedEvents events) {
		final var to = Owners.konfigyr();
		final var from = Owners.johnDoe();

		limitPrivateArtifacts(to, 1);

		assertThatExceptionOfType(ArtifactLimitReachedException.class)
				.isThrownBy(() -> transfers.request(to, "com.konfigyr", from))
				.returns(ArtifactLimitReachedException.ErrorCode.TRANSFER_LIMIT_REACHED, ArtifactLimitReachedException::getCode);

		assertThat(transfers.findOutgoing(to, SearchQuery.of(Pageable.ofSize(20))))
				.as("no transfer should be created for the rejected request")
				.noneMatch(it -> it.groupId().equals("com.konfigyr") && it.from().equals(from)
						&& it.state() == TransferState.PENDING);

		assertThat(events.ofType(ArtifactoryEvent.OwnershipTransferRequested.class)).isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should fail to request a transfer when the receiving namespace has no private artifact value")
	void shouldFailToRequestTransferWithoutPrivateArtifactValue() {
		final var to = Owners.konfigyr();

		doReturn(Optional.empty()).when(features).get(to.slug(), ArtifactoryFeatures.PRIVATE_ARTIFACTS_COUNT);

		assertThatExceptionOfType(ArtifactLimitReachedException.class)
				.isThrownBy(() -> transfers.request(to, "com.konfigyr", Owners.johnDoe()))
				.returns(ArtifactLimitReachedException.ErrorCode.TRANSFER_NOT_ALLOWED, ArtifactLimitReachedException::getCode);
	}

	@Test
	@Transactional
	@DisplayName("should fail to request a transfer that only fits without another pending transfer to the same namespace")
	void shouldFailToRequestTransferOverLimitReservedByPendingTransfer() {
		final var to = Owners.konfigyr();

		limitPrivateArtifacts(to, 2);

		transfers.request(to, "com.konfigyr", Owners.johnDoe());

		assertThatExceptionOfType(ArtifactLimitReachedException.class)
				.isThrownBy(() -> transfers.request(to, "com.konfigyr", Owners.ebf()))
				.returns(ArtifactLimitReachedException.ErrorCode.TRANSFER_LIMIT_REACHED, ArtifactLimitReachedException::getCode);
	}

	@Test
	@Transactional
	@DisplayName("should request a transfer that fits next to another pending transfer to the same namespace")
	void shouldRequestTransferWithinLimitWithPendingTransfer() {
		final var to = Owners.konfigyr();

		limitPrivateArtifacts(to, 3);

		transfers.request(to, "com.konfigyr", Owners.johnDoe());

		assertThat(transfers.request(to, "com.konfigyr", Owners.ebf()).state()).isEqualTo(TransferState.PENDING);
	}

	@Test
	@Transactional
	@DisplayName("should release the reserved private artifacts when a pending transfer is rejected or cancelled")
	void shouldReleaseReservationWhenTransferIsResolved() {
		final var to = Owners.konfigyr();

		limitPrivateArtifacts(to, 2);

		final var rejected = transfers.request(to, "com.konfigyr", Owners.johnDoe());
		transfers.reject(rejected);

		final var cancelled = transfers.request(to, "com.konfigyr", Owners.ebf());
		transfers.cancel(cancelled);

		assertThat(transfers.request(to, "com.konfigyr", Owners.johnDoe()).state()).isEqualTo(TransferState.PENDING);
	}

	@Test
	@Transactional
	@DisplayName("should report the duplicate request when the same transfer is already pending at the limit")
	void shouldReportDuplicateRequestBeforeReservedLimit() {
		final var to = Owners.konfigyr();

		limitPrivateArtifacts(to, 2);

		transfers.request(to, "com.konfigyr", Owners.johnDoe());

		assertThatExceptionOfType(ArtifactOwnershipTransferAlreadyRequestedException.class)
				.isThrownBy(() -> transfers.request(to, "com.konfigyr", Owners.johnDoe()));
	}

	@Test
	@Transactional
	@DisplayName("should accept every pending transfer that fits on its own when they are accepted one by one")
	void shouldAcceptPendingTransfersIndividually() {
		final var to = Owners.konfigyr();

		limitPrivateArtifacts(to, 3);

		final var first = transfers.request(to, "com.konfigyr", Owners.johnDoe());
		final var second = transfers.request(to, "com.konfigyr", Owners.ebf());

		assertThat(transfers.accept(first).state()).isEqualTo(TransferState.ACCEPTED);
		assertThat(transfers.accept(second).state()).isEqualTo(TransferState.ACCEPTED);
	}

	@Test
	@Transactional
	@DisplayName("should never block a transfer of public artifacts only because of reserved private artifacts")
	void shouldNotBlockPublicOnlyTransferWithReservedArtifacts() {
		final var to = Owners.konfigyr();

		limitPrivateArtifacts(to, 2);

		transfers.request(to, "com.konfigyr", Owners.johnDoe());

		context.update(ARTIFACTS)
				.set(ARTIFACTS.VISIBILITY, "PUBLIC")
				.where(ARTIFACTS.GROUP_ID.eq("com.konfigyr"), ARTIFACTS.NAMESPACE_ID.eq(Owners.ebf().id().get()))
				.execute();

		assertThat(transfers.request(to, "com.konfigyr", Owners.ebf()).privateArtifacts()).isZero();
	}

	@Test
	@Transactional
	@DisplayName("should expose the reserved private artifacts only for pending transfers")
	void shouldExposeReservedPrivateArtifactsOfPendingTransfers() {
		final var to = Owners.konfigyr();

		final var pending = transfers.request(to, "com.konfigyr", Owners.johnDoe());

		assertThat(pending.privateArtifacts()).isEqualTo(1);
		assertThat(transfers.findById(to, pending.id())).get()
				.returns(1, ArtifactOwnershipTransfer::privateArtifacts);
		assertThat(transfers.findOutgoing(to, SearchQuery.of(Pageable.ofSize(20))))
				.filteredOn(it -> it.id().equals(pending.id()))
				.singleElement()
				.returns(1, ArtifactOwnershipTransfer::privateArtifacts);

		assertThat(transfers.reject(pending).privateArtifacts()).isNull();
		assertThat(transfers.findById(to, pending.id())).get()
				.returns(null, ArtifactOwnershipTransfer::privateArtifacts);
	}

}
