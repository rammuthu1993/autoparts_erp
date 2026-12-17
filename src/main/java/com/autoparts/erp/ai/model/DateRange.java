package com.autoparts.erp.ai.model;

import java.time.LocalDate;

public record DateRange(
	    LocalDate fromDate,
	    LocalDate toDate
	) {}
