package com.fundledger.domain;

import java.util.UUID;

public record Investor(UUID id, String name) {

	public Investor {
		if (name == null || name.isBlank()) {
			throw new InvalidLedgerInputException("Investor name must not be blank");
		}
	}
}
