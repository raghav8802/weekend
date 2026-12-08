package com.weekend.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * ownerPhones: comma-separated mobiles that are always team owners (the way in before anyone else is added).
 */
@ConfigurationProperties("app")
public record AppProperties(String brandName, String ownerPhones, Leads leads, Pricing pricing, Demo demo) {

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
     * Test switches for local and staging. otpOnScreen: show the login code on screen
     * instead of sending an SMS. payments: use the test checkout instead of a real payment gateway.
     */
    public record Demo(boolean otpOnScreen, boolean payments) {
    }
}
