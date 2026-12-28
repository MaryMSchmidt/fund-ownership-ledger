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
		Instant recordedAt) {

	public LedgerEntry {
		Objects.requireNonNull(fromHolderId, "fromHolderId");
		Objects.requireNonNull(toHolderId, "toHolderId");
	}
}
