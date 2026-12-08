package com.weekend.app.notify;

/**
 * Every message the site sends. Each needs an approved WhatsApp template with the same name in MSG91
 * (body variables {{1}}, {{2}}... in the order given here). An SMS backup is used when the environment
 * variable MSG91_FLOW_<NAME> holds a DLT-approved flow id.
 */
public enum Message {
    /** {{1}} guest name, {{2}} farmhouse, {{3}} dates, {{4}} booking reference, {{5}} amount paid, {{6}} link. */
    BOOKING_CONFIRMED_GUEST,
    /** {{1}} host name, {{2}} farmhouse, {{3}} dates, {{4}} guest name, {{5}} guests, {{6}} payout, {{7}} link. */
    BOOKING_CONFIRMED_HOST,
    /** {{1}} reference, {{2}} farmhouse, {{3}} dates, {{4}} amount. */
    BOOKING_TEAM_ALERT,
    /** {{1}} guest name, {{2}} farmhouse, {{3}} link to try again. */
    PAYMENT_FAILED_GUEST,
    /** {{1}} guest name, {{2}} reference, {{3}} farmhouse, {{4}} refund amount, {{5}} reason. */
    BOOKING_CANCELLED_GUEST,
    /** {{1}} host name, {{2}} reference, {{3}} farmhouse, {{4}} dates, {{5}} reason. */
    BOOKING_CANCELLED_HOST,
    /** {{1}} guest name, {{2}} farmhouse, {{3}} date, {{4}} host name, {{5}} host phone, {{6}} link. */
    STAY_REMINDER_GUEST,
    /** {{1}} host name, {{2}} farmhouse, {{3}} date, {{4}} guest name, {{5}} guest phone, {{6}} guests. */
    STAY_REMINDER_HOST,
    /** {{1}} host name, {{2}} amount, {{3}} reference. */
    PAYOUT_SENT_HOST,
    /** {{1}} host name, {{2}} farmhouse, {{3}} last day, {{4}} link. */
    PLAN_ENDING_HOST,
    /** {{1}} host name, {{2}} guest first name, {{3}} date, {{4}} guests, {{5}} enquiry reference. */
    NEW_ENQUIRY_HOST,
    /** {{1}} host name, {{2}} farmhouse, {{3}} dates, {{4}} guests, {{5}} payout, {{6}} accept by, {{7}} link. */
    BOOKING_REQUEST_HOST,
    /** {{1}} guest name, {{2}} farmhouse, {{3}} dates, {{4}} accept-by time. */
    BOOKING_REQUESTED_GUEST,
    /** {{1}} guest name, {{2}} farmhouse, {{3}} dates, {{4}} amount to pay, {{5}} pay-by time, {{6}} link. */
    BOOKING_APPROVED_GUEST,
    /** {{1}} guest name, {{2}} farmhouse, {{3}} dates, {{4}} reason, {{5}} link to search. */
    BOOKING_DECLINED_GUEST,
    /** {{1}} host name, {{2}} reference, {{3}} farmhouse, {{4}} amount claimed, {{5}} reason. Team only. */
    DEPOSIT_CLAIM_TEAM,
    /** {{1}} guest name, {{2}} farmhouse, {{3}} link to review. */
    REVIEW_REQUEST_GUEST,
    /** {{1}} guest name, {{2}} amount, {{3}} reference. */
    DEPOSIT_RETURNED_GUEST,
    /** {{1}} guest name, {{2}} amount due, {{3}} farmhouse, {{4}} due date, {{5}} link. */
    BALANCE_DUE_GUEST;

    public String template() {
        return "weekend_" + name().toLowerCase();
    }
}
