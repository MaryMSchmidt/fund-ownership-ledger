package com.fundledger.domain;

public class InvalidLedgerInputException extends RuntimeException {

	public InvalidLedgerInputException(String message) {
		super(message);
	}
}
