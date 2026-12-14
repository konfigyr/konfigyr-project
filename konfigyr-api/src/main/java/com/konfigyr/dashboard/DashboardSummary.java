package com.konfigyr.dashboard;

import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.io.Serial;
import java.io.Serializable;

/**
 * Rolled-up counts for a namespace, powering the namespace overview page with a single request
 * instead of one call per module.
 *
 * @param services service count and, when the namespace's plan enforces one, the service limit
 * @param members member count and, when the namespace's plan enforces one, the member limit
 * @param keysets keyset count and, when the namespace's plan enforces one, the keyset limit
 * @param openChangeRequests number of open change requests across all the namespace's services
 * @param activeConfigurations number of currently active configuration properties across all the namespace's services
 * @param artifactsOwned number of artifacts owned by the namespace
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@ValueObject
public record DashboardSummary(
		Services services,
		Members members,
		Keysets keysets,
		long openChangeRequests,
		long activeConfigurations,
		long artifactsOwned
) implements Serializable {

	@Serial
	private static final long serialVersionUID = 3050927164630017341L;

	/**
	 * Service count and, when the namespace's plan enforces one, the service limit.
	 *
	 * @param count number of services currently managed by the namespace
	 * @param limit maximum number of services allowed by the namespace's plan, or {@literal null} when unlimited
	 */
	public record Services(long count, @Nullable Long limit) implements Serializable {

		@Serial
		private static final long serialVersionUID = 5492176038215570419L;
	}

	/**
	 * Member count and, when the namespace's plan enforces one, the member limit.
	 *
	 * @param count number of members currently in the namespace
	 * @param limit maximum number of members allowed by the namespace's plan, or {@literal null} when unlimited
	 */
	public record Members(long count, @Nullable Long limit) implements Serializable {

		@Serial
		private static final long serialVersionUID = 8318084617731072072L;
	}

	/**
	 * Keyset count and, when the namespace's plan enforces one, the keyset limit.
	 *
	 * @param count number of KMS keysets owned by the namespace, whatever their state is
	 * @param limit maximum number of keysets allowed by the namespace's plan, or {@literal null} when unlimited
	 */
	public record Keysets(long count, @Nullable Long limit) implements Serializable {

		@Serial
		private static final long serialVersionUID = 6204519837402915868L;
	}

}
