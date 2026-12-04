package com.jnapanam.sportszone.payment.gateway;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RazorpayGatewayRejectionTest {
 @Test void rejectedPaymentReturnsSafeActionableText() {
  assertTrue(RazorpayGateway.rejectionMessage(401).contains("credentials"));
  assertTrue(RazorpayGateway.rejectionMessage(403).contains("merchant account"));
  assertTrue(RazorpayGateway.rejectionMessage(400).contains("booking number"));
  assertFalse(RazorpayGateway.rejectionMessage(500).contains("Authorization"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400, "unavailable").contains("refund"));
  assertFalse(RazorpayGateway.refundRejectionMessage(400, "unavailable").contains("create the payment order"));
  assertTrue(RazorpayGateway.refundRejectionMessage(403, "unavailable").contains("merchant account"));
  assertEquals("INSUFFICIENT_BALANCE",RazorpayGateway.refundErrorCategory(null,
    "Your account does not have enough balance to carry out the refund operation."));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,
    "Your account does not have enough balance to carry out the refund operation.").contains("balance is insufficient"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,
    "The payment status should be captured for action to be taken.").contains("not captured"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,
    "Refunds cannot be created on your account.").contains("disabled refunds"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,
    "Partial refund is currently not supported for this payment method.").contains("partial refund"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,
    "The refund amount provided is greater than amount captured.").contains("remaining captured amount"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,
    "The payment has been fully refunded already.").contains("already refunded"));
  String sensitive="payment_id pay_sensitive and secret xyz";
  assertEquals("UNCLASSIFIED",RazorpayGateway.refundErrorCategory(null,sensitive));
  assertFalse(RazorpayGateway.refundRejectionMessage(400,null,sensitive).contains("pay_sensitive"));
 }
 @Test void razorpayDiagnosticTokenMustNotLogUntrustedDescriptionOrCredentials(){
  assertEquals("BAD_REQUEST_ERROR",RazorpayGateway.safeToken("BAD_REQUEST_ERROR"));
  assertEquals("unavailable",RazorpayGateway.safeToken("A sensitive error with spaces or secrets"));
  assertEquals("unavailable",RazorpayGateway.safeToken("X".repeat(80)));
 }

 @Test void classifiesKnownRefundFailureDescriptionsWithoutEchoingProviderText(){
  assertEquals("REFUNDS_DISABLED",RazorpayGateway.refundErrorCategory(null,"Refunds are disabled for this account."));
  assertEquals("PARTIAL_UNSUPPORTED",RazorpayGateway.refundErrorCategory(null,"Partial refund is not supported."));
  assertEquals("METHOD_UNSUPPORTED",RazorpayGateway.refundErrorCategory(null,"Refund not supported for this payment method."));
  assertEquals("NOT_CAPTURED",RazorpayGateway.refundErrorCategory(null,"Payment must be captured before refund."));
  assertEquals("ALREADY_REFUNDED",RazorpayGateway.refundErrorCategory(null,"Refund has already been processed."));
  assertEquals("EXCEEDS_REFUNDABLE",RazorpayGateway.refundErrorCategory(null,"Refund amount is greater than the available amount."));
  assertEquals("INVALID_PAYMENT_ID",RazorpayGateway.refundErrorCategory(null,"payment_id is not a valid id"));
  assertEquals("INVALID_FIELDS",RazorpayGateway.refundErrorCategory(null,"Extra field was supplied."));
  assertEquals("IN_PROGRESS",RazorpayGateway.refundErrorCategory(null,"Another payment operation is in progress."));
  assertEquals("DISPUTED",RazorpayGateway.refundErrorCategory(null,"Refund blocked due to payment dispute."));
  assertEquals("UNCLASSIFIED",RazorpayGateway.refundErrorCategory(null,"unrecognized private provider detail"));
 }
 @Test void mapsRefundHttpStatusesAndFailureCategoriesToSafeSupportMessages(){
  assertTrue(RazorpayGateway.refundRejectionMessage(401,null).contains("credentials"));
  assertTrue(RazorpayGateway.refundRejectionMessage(403,null).contains("not enabled"));
  assertTrue(RazorpayGateway.refundRejectionMessage(409,null).contains("processing another request"));
  assertTrue(RazorpayGateway.refundRejectionMessage(429,null).contains("processing another request"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,"Refunds are disabled for this account").contains("disabled"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,"Refund not supported for this payment method").contains("payment method"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,"Another payment operation is in progress").contains("another operation"));
  assertTrue(RazorpayGateway.refundRejectionMessage(400,null,"Refund blocked due to payment dispute").contains("dispute"));
  assertTrue(RazorpayGateway.refundRejectionMessage(500,null).contains("could not confirm"));
 }
 @Test void mapsOrderRejectionStatusesToStableUserFacingMessages(){
  assertTrue(RazorpayGateway.rejectionMessage(401).contains("credentials"));
  assertTrue(RazorpayGateway.rejectionMessage(403).contains("not enabled"));
  assertTrue(RazorpayGateway.rejectionMessage(429).contains("busy"));
  assertTrue(RazorpayGateway.rejectionMessage(422).contains("booking number"));
  assertTrue(RazorpayGateway.rejectionMessage(503).contains("could not process"));
 }

}
