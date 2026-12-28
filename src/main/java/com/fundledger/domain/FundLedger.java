package com.fundledger.domain;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class FundLedger {

	// A fixed all-zero id, which UUID.randomUUID() never produces.
	public static final UUID UNISSUED = new UUID(0, 0);

	private final UUID id;
	private final String name;
	private final long totalUnits;
	private final Clock clock;
	private final List<LedgerEntry> entries = new ArrayList<>();

	public FundLedger(UUID id, String name, long totalUnits, Clock clock) {
		if (name == null || name.isBlank()) {
			throw new InvalidLedgerInputException("Fund name must not be blank");
		}
		if (totalUnits < 1) {
			throw new InvalidLedgerInputException("Total units must be at least 1");
		}
		this.id = id;
		this.name = name;
		this.totalUnits = totalUnits;
		this.clock = clock;
	}

	public LedgerEntry issue(UUID investorId, long units) {
		requireInvestor(investorId);
		return move(EntryType.ISSUANCE, UNISSUED, investorId, units);
	}

	public LedgerEntry transfer(UUID fromInvestorId, UUID toInvestorId, long units) {
		requireInvestor(fromInvestorId);
		requireInvestor(toInvestorId);
		if (fromInvestorId.equals(toInvestorId)) {
			throw new InvalidLedgerInputException("Investor cannot transfer units to themselves");
		}
		return move(EntryType.TRANSFER, fromInvestorId, toInvestorId, units);
	}

	public Map<UUID, Long> holdings() {
		Map<UUID, Long> holdings = balances();
		holdings.remove(UNISSUED);
		holdings.values().removeIf(units -> units == 0);
		return holdings;
	}

	public long unissuedUnits() {
		return balances().get(UNISSUED);
	}

	public List<LedgerEntry> entries() {
		return List.copyOf(entries);
	}

	public UUID id() {
		return id;
	}

	public String name() {
		return name;
	}

	public long totalUnits() {
		return totalUnits;
	}

	private static void requireInvestor(UUID investorId) {
		if (investorId == null) {
			throw new InvalidLedgerInputException("Investor is required");
		}
		if (investorId.equals(UNISSUED)) {
			throw new InvalidLedgerInputException("UNISSUED is not an investor");
		}
	}

	private LedgerEntry move(EntryType type, UUID fromHolderId, UUID toHolderId, long units) {
		if (units < 1) {
			throw new InvalidLedgerInputException("Units must be at least 1");
		}
		// Comparing with what the sender holds avoids an addition that could overflow.
		long available = balances().getOrDefault(fromHolderId, 0L);
		if (units > available) {
			throw new InsufficientUnitsException();
		}
		LedgerEntry entry = new LedgerEntry(
				entries.size() + 1, type, fromHolderId, toHolderId, units, clock.instant());
		entries.add(entry);
		return entry;
	}

	private Map<UUID, Long> balances() {
		Map<UUID, Long> balances = new HashMap<>();
		balances.put(UNISSUED, totalUnits);
		for (LedgerEntry entry : entries) {
			balances.merge(entry.fromHolderId(), -entry.units(), Long::sum);
			balances.merge(entry.toHolderId(), entry.units(), Long::sum);
		}
		return balances;
	}
}
