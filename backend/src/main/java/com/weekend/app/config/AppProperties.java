package com.weekend.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record AppProperties(String brandName, Admin admin, Leads leads, Pricing pricing, Demo demo) {

    public record Admin(String username, String password) {
    }

    public record Leads(int maxPerHourPerIp) {
    }

    /** Every price the platform charges, in whole rupees, including GST where the guest or host pays us. */
    public record Pricing(
            int freeContactsPerMonth,
            int contactPackSize,
            int contactPackPrice,
            int plannerPassPrice,
            int protectionFeePercent,
            int protectionFeeMin,
            int gstPercent,
            int addonCommissionPercent,
            int planMonthly,
            int planYearly,
            int boostPerWeek,
            int foundingSlots) {
    }

    /**
     * Demo switches. seed: add sample farmhouses on start. otpOnScreen: show the login code on screen
     * instead of sending an SMS. payments: use the test checkout instead of a real payment gateway.
     */
    public record Demo(boolean seed, boolean otpOnScreen, boolean payments) {
    }
}
