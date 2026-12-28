package com.fundledger.domain;

public class InsufficientUnitsException extends RuntimeException {

	public InsufficientUnitsException() {
		super("Not enough units available");
	}
}
