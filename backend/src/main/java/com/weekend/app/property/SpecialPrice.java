package com.weekend.app.property;

import java.time.LocalDate;

/** A price for one date that replaces the weekday or weekend price, e.g. New Year's Eve. */
public record SpecialPrice(LocalDate day, String label, Integer dayUsePrice, Integer nightPrice) {
}
