package com.fundledger.service;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import com.fundledger.domain.FundLedger;
import com.fundledger.domain.Investor;
import com.fundledger.domain.LedgerEntry;
import com.fundledger.domain.LedgerSnapshot;
import com.fundledger.service.Ownership.Holder;

@Service
public class OwnershipService {

	// Ids are compared as text because UUID's own ordering does not match how ids are written.
	private static final Comparator<Holder> LARGEST_FIRST = Comparator.comparingLong(Holder::units)
			.reversed()
			.thenComparing(holder -> holder.investorId().toString());

	private final Map<UUID, Investor> investors = new ConcurrentHashMap<>();
	private final Map<UUID, FundLedger> funds = new ConcurrentHashMap<>();
	private final Clock clock;

	public OwnershipService(Clock clock) {
		this.clock = clock;
	}

	public Investor createInvestor(String name) {
		Investor investor = new Investor(UUID.randomUUID(), name);
		investors.put(investor.id(), investor);
		return investor;
	}

	public Ownership createFund(String name, long totalUnits) {
		FundLedger fund = new FundLedger(UUID.randomUUID(), name, totalUnits, clock);
		funds.put(fund.id(), fund);
		return ownership(fund.id());
	}

	public LedgerEntry issue(UUID fundId, UUID investorId, long units, String idempotencyKey) {
		FundLedger fund = findFund(fundId);
		findInvestor(investorId);
		return fund.issue(investorId, units, idempotencyKey);
	}

	public LedgerEntry transfer(
			UUID fundId, UUID fromInvestorId, UUID toInvestorId, long units, String idempotencyKey) {
		FundLedger fund = findFund(fundId);
		findInvestor(fromInvestorId);
		findInvestor(toInvestorId);
		return fund.transfer(fromInvestorId, toInvestorId, units, idempotencyKey);
	}

	public Ownership ownership(UUID fundId) {
		FundLedger fund = findFund(fundId);
		LedgerSnapshot snapshot = fund.snapshot();
		List<Holder> holders = snapshot.holdings().entrySet().stream()
				.map(holding -> new Holder(
						holding.getKey(), findInvestor(holding.getKey()).name(), holding.getValue()))
				.sorted(LARGEST_FIRST)
				.toList();
		return new Ownership(
				fund.id(), fund.name(), fund.totalUnits(), snapshot.unissuedUnits(), holders);
	}

	public List<LedgerEntry> entries(UUID fundId) {
		return findFund(fundId).entries();
	}

	private FundLedger findFund(UUID fundId) {
		FundLedger fund = funds.get(fundId);
		if (fund == null) {
			throw new NotFoundException("Fund not found");
		}
		return fund;
	}

	private Investor findInvestor(UUID investorId) {
		Investor investor = investors.get(investorId);
		if (investor == null) {
			throw new NotFoundException("Investor not found");
		}
		return investor;
	}
}
