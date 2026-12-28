package com.fundledger.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record LedgerEntry(
		long sequence,
		EntryType type,
		UUID fromHolderId,
		UUID toHolderId,
		long units,
		String idempotencyKey,
		Instant recordedAt) {

	public LedgerEntry {
		Objects.requireNonNull(fromHolderId, "fromHolderId");
		Objects.requireNonNull(toHolderId, "toHolderId");
		Objects.requireNonNull(idempotencyKey, "idempotencyKey");
	}

	boolean hasDetails(EntryType type, UUID fromHolderId, UUID toHolderId, long units) {
		return this.type == type
				&& this.fromHolderId.equals(fromHolderId)
				&& this.toHolderId.equals(toHolderId)
				&& this.units == units;
	}
}
