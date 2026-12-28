package com.fundledger.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.fundledger.domain.Investor;
import com.fundledger.service.OwnershipService;

import jakarta.validation.Valid;

@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
public class InvestorController {

	private final OwnershipService service;

	public InvestorController(OwnershipService service) {
		this.service = service;
	}

	@PostMapping("/investors")
	@ResponseStatus(HttpStatus.CREATED)
	public InvestorResponse createInvestor(@Valid @RequestBody CreateInvestorRequest request) {
		Investor investor = service.createInvestor(request.name());
		return new InvestorResponse(investor.id(), investor.name());
	}
}
