package com.fundledger.domain;

public class InsufficientUnitsException extends RuntimeException {

	public InsufficientUnitsException(long requested, long available) {
		super("Requested " + requested + " units but only " + available + " are available");
	}
}
