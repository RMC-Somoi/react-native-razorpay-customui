#import <XCTest/XCTest.h>

#import <math.h>

#import "../payments/RZPNativeDataFilter.h"
#import "../payments/RZPPaymentEnvelope.h"

@interface RZPNativeDataFilterTests : XCTestCase
@end

@implementation RZPNativeDataFilterTests

- (void)testPublicDataUsesOneRecursiveFailClosedAllowlist
{
  NSDictionary<NSString *, id> *filtered = RZPFilterPublicNativeData(@{
    @"method" : @"upi",
    @"reason" : @"declined",
    @"customer_contact" : @"9000000000",
    @"upi-vpa" : @"customer@upi",
    @"cardholderName" : @"Fixture User",
    @"unknown" : @"must not cross",
    @"nested" : @{
      @"status" : @"failed",
      @"session_token" : @"session-secret",
      @"account-number" : @"000011112222",
      @"visible" : @YES,
    },
    @"items" : @[
      @{ @"action" : @"link", @"OTP" : @"123456", @"alias" : @"unknown" },
      @"unlabelled secret",
    ],
  });

  XCTAssertEqualObjects(filtered, @{
    @"method" : @"upi",
    @"reason" : @"declined",
  });
}

- (void)testContainerKeysRejectScalarValues
{
  NSDictionary<NSString *, id> *filtered = RZPFilterPublicNativeData(@{
    @"metadata" : @"4111111111111111",
    @"details" : @123456,
    @"card" : @"4111111111111111",
    @"method" : @{ @"status" : @"must not cross" },
  });

  XCTAssertEqualObjects(filtered, @{});
}

- (void)testNonFiniteNumbersCannotInvalidateAnOtherwiseValidEnvelope
{
  NSString *json = RZPPaymentSerializeSuccessEnvelope(@"pay_fixture", @{
    @"amount" : @(NAN),
    @"method" : @"card",
  });
  NSDictionary *envelope = [NSJSONSerialization
      JSONObjectWithData:[json dataUsingEncoding:NSUTF8StringEncoding]
                 options:0
                   error:nil];
  XCTAssertEqualObjects(envelope[@"data"], @{ @"method" : @"card" });
}

- (void)testAllowedContainersStillFilterNestedAliasesAndArrays
{
  NSDictionary<NSString *, id> *filtered = RZPFilterPublicNativeData(@{
    @"metadata" : @{
      @"status" : @"failed",
      @"error-code" : @17,
      @"contact" : @"9000000000",
      @"details" : @[
        @{ @"reason" : @"bank_declined", @"sessionToken" : @"token" },
        @"unlabelled values are not safe metadata",
      ],
    },
  });

  XCTAssertEqualObjects(filtered, @{
    @"metadata" : @{
      @"status" : @"failed",
      @"error-code" : @17,
      @"details" : @[ @{ @"reason" : @"bank_declined" } ],
    },
  });
}

- (void)testTypedPaymentFieldsAreExtractedBeforePublicDataFiltering
{
  NSDictionary<NSString *, id> *data = @{
    @"razorpay_order_id" : @"order_fixture",
    @"razorpay_signature" : @"signature_fixture",
    @"method" : @"card",
  };

  XCTAssertEqualObjects(RZPFirstNonEmptyString(data, RZPPaymentOrderIDAliases()),
                        @"order_fixture");
  XCTAssertEqualObjects(RZPFirstNonEmptyString(data, RZPPaymentSignatureAliases()),
                        @"signature_fixture");
  XCTAssertEqualObjects(RZPFilterPublicNativeData(data), @{ @"method" : @"card" });
}

- (void)testFilteringAndPaymentEnvelopeAreTotalForArbitraryCallbackValues
{
  NSArray *malformedValues = @[
    NSNull.null,
    @[],
    @42,
    @"not a dictionary",
  ];
  for (id value in malformedValues) {
    NSDictionary *filtered = nil;
    XCTAssertNoThrow(filtered = RZPFilterPublicNativeData(value));
    XCTAssertEqualObjects(filtered, @{});
    NSString *invalid = @"not evaluated";
    XCTAssertNoThrow(invalid = RZPPaymentSerializeSuccessEnvelope(@" ", value));
    XCTAssertNil(invalid);
    NSString *json = nil;
    XCTAssertNoThrow(json = RZPPaymentSerializeSuccessEnvelope(@"pay_fixture", value));
    NSDictionary *envelope = [NSJSONSerialization
        JSONObjectWithData:[json dataUsingEncoding:NSUTF8StringEncoding]
                   options:0
                     error:nil];
    XCTAssertEqualObjects(envelope, @{ @"paymentId" : @"pay_fixture", @"data" : @{} });
  }
  NSDictionary *filtered = nil;
  XCTAssertNoThrow(filtered = RZPFilterPublicNativeData(nil));
  XCTAssertEqualObjects(filtered, @{});
  NSString *json = @"not evaluated";
  XCTAssertNoThrow(json = RZPPaymentSerializeSuccessEnvelope(nil, nil));
  XCTAssertNil(json);
}

- (void)testPaymentEnvelopeUsesDictionaryAliasOnlyWhenCallbackIDIsInvalid
{
  NSDictionary *data = @{
    @"razorpay_payment_id" : @"pay_alias",
    @"method" : @"upi",
  };
  NSString *fromAlias = RZPPaymentSerializeSuccessEnvelope(NSNull.null, data);
  NSDictionary *aliasEnvelope = [NSJSONSerialization
      JSONObjectWithData:[fromAlias dataUsingEncoding:NSUTF8StringEncoding]
                 options:0
                   error:nil];
  XCTAssertEqualObjects(aliasEnvelope[@"paymentId"], @"pay_alias");

  NSString *authoritative = RZPPaymentSerializeSuccessEnvelope(@"pay_callback", data);
  NSDictionary *authoritativeEnvelope = [NSJSONSerialization
      JSONObjectWithData:[authoritative dataUsingEncoding:NSUTF8StringEncoding]
                 options:0
                   error:nil];
  XCTAssertEqualObjects(authoritativeEnvelope[@"paymentId"], @"pay_callback");
}

- (void)testCancellationDetectionAcceptsOnlyKnownStringDescriptions
{
  XCTAssertTrue(RZPPaymentCallbackIndicatesCancellation(0, NSNull.null));
  XCTAssertTrue(RZPPaymentCallbackIndicatesCancellation(7, @"Payment cancelled by user"));
  XCTAssertFalse(RZPPaymentCallbackIndicatesCancellation(7, @[]));
  XCTAssertFalse(RZPPaymentCallbackIndicatesCancellation(7, @42));
}

- (void)testRecursiveFilterDropsCyclicContainers
{
  NSMutableDictionary *cycle = [NSMutableDictionary new];
  cycle[@"metadata"] = cycle;
  cycle[@"method"] = @"upi";

  NSDictionary *filtered = nil;
  XCTAssertNoThrow(filtered = RZPFilterPublicNativeData(cycle));
  XCTAssertEqualObjects(filtered, @{ @"method" : @"upi", @"metadata" : @{} });
}

@end
