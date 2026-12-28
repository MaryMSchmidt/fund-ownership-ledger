package com.fundledger.domain;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class InvestorTest {

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   "})
	void rejectsBlankInvestorName(String name) {
		assertThatThrownBy(() -> new Investor(UUID.randomUUID(), name))
				.isInstanceOf(InvalidLedgerInputException.class);
	}
}
