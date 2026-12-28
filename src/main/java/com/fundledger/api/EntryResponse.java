package com.fundledger.api;

import java.time.Instant;

import com.fundledger.domain.EntryType;
import com.fundledger.domain.FundLedger;
import com.fundledger.domain.LedgerEntry;

public record EntryResponse(
		long sequence, EntryType type, String from, String to, long units, Instant recordedAt) {

	static EntryResponse of(LedgerEntry entry) {
		String from = entry.fromHolderId().equals(FundLedger.UNISSUED)
				? "UNISSUED"
				: entry.fromHolderId().toString();
		return new EntryResponse(
				entry.sequence(), entry.type(), from, entry.toHolderId().toString(),
				entry.units(), entry.recordedAt());
	}
}
