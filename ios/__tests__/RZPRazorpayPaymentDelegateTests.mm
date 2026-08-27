#import <XCTest/XCTest.h>

#import "../sdk/RZPRazorpayPaymentDelegate.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPRazorpayPaymentDelegate (CallbackFixtures)
- (void)onPaymentSuccess:(id)paymentID andData:(id)response;
- (void)onPaymentError:(int32_t)code
           description:(id)description
               andData:(id)response;
@end

@interface RZPRazorpayPaymentDelegateTests : XCTestCase
@end

@implementation RZPRazorpayPaymentDelegateTests

- (void)testForwardsDataBearingSuccessFixture
{
  RZPFakePaymentCallbackTarget *target = [RZPFakePaymentCallbackTarget new];
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:target];
  NSDictionary *fixture = @{
    @"razorpay_order_id" : @"order_fixture",
    @"razorpay_signature" : @"signature_fixture",
  };

  [delegate onPaymentSuccess:@"pay_fixture" andData:fixture];

  XCTAssertEqualObjects(target.paymentID, @"pay_fixture");
  XCTAssertEqualObjects(target.successData, fixture);
}

- (void)testForwardsDataBearingFailureFixture
{
  RZPFakePaymentCallbackTarget *target = [RZPFakePaymentCallbackTarget new];
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:target];
  NSDictionary *fixture = @{ @"reason" : @"cancelled" };

  [delegate onPaymentError:2 description:@"Payment cancelled" andData:fixture];

  XCTAssertEqual(target.errorCode, 2);
  XCTAssertEqualObjects(target.errorDescription, @"Payment cancelled");
  XCTAssertEqualObjects(target.errorData, fixture);
}

- (void)testForwardsArbitraryRuntimeCallbackObjectsWithoutCasting
{
  RZPFakePaymentCallbackTarget *target = [RZPFakePaymentCallbackTarget new];
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:target];

  XCTAssertNoThrow([delegate onPaymentSuccess:NSNull.null andData:@[]]);
  XCTAssertEqualObjects(target.paymentID, NSNull.null);
  XCTAssertEqualObjects(target.successData, @[]);

  XCTAssertNoThrow([delegate onPaymentError:7 description:@42 andData:@"bad data"]);
  XCTAssertEqualObjects(target.errorDescription, @42);
  XCTAssertEqualObjects(target.errorData, @"bad data");
}

@end
