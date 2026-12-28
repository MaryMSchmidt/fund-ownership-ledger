package com.fundledger.service;

import java.util.List;
import java.util.UUID;

public record Ownership(
		UUID fundId, String fundName, long totalUnits, long unissuedUnits, List<Holder> holders) {

	public record Holder(UUID investorId, String name, long units) {
	}
}
