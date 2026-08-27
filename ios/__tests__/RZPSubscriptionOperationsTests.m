#import <XCTest/XCTest.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../subscriptions/RZPSubscriptionOperations.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPSubscriptionOperationsTests : XCTestCase
@end

@implementation RZPSubscriptionOperationsTests

- (NSDictionary<NSString *, id> *)JSONObjectFromTarget:(RZPRecordingSettlementTarget *)target
{
  NSData *data = [target.value dataUsingEncoding:NSUTF8StringEncoding];
  return [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
}

- (RZPOperationDispatcher *)dispatcherWithFactory:(RZPFakeRazorpaySDKFactory *)factory
{
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return nil;
      }
      factory:factory];
  RZPSubscriptionOperations *operations = [[RZPSubscriptionOperations alloc]
      initWithSDKOwner:owner
      timeoutScheduler:^dispatch_block_t(__unused NSTimeInterval delay,
                                          __unused dispatch_block_t action) {
        return ^{
        };
      }
      timeout:10];
  return [[RZPOperationDispatcher alloc] initWithHandlers:operations.handlers];
}

- (void)testSubscriptionIDPathPreservesUInt64AmountAsString
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.nonInteractiveSubscriptionAmount = UINT64_MAX;
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"subscriptions.getAmount.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"subscriptionId\":\"sub_123\"}"
                         target:target];

  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;
  XCTAssertEqualObjects(SDK.lastSubscriptionID, @"sub_123");
  XCTAssertEqualObjects([self JSONObjectFromTarget:target][@"amount"], @"18446744073709551615");
  XCTAssertEqual(SDK.closeCount, 1);
}

- (void)testOptionsPathForwardsOptionsAndRejectsAmbiguousPayload
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.nonInteractiveSubscriptionAmount = 12500;
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"subscriptions.getAmount.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"options\":{\"plan_id\":\"plan_123\"}}"
                         target:target];

  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;
  XCTAssertEqualObjects(SDK.lastSubscriptionOptions, (@{ @"plan_id" : @"plan_123" }));
  XCTAssertEqualObjects([self JSONObjectFromTarget:target][@"amount"], @"12500");

  RZPRecordingSettlementTarget *ambiguous = [RZPRecordingSettlementTarget new];
  [dispatcher dispatchOperation:@"subscriptions.getAmount.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"subscriptionId\":\"sub_123\",\"options\":{}}"
                         target:ambiguous];
  XCTAssertEqualObjects(ambiguous.error.code, @"E_INVALID_ARGUMENT");
}

@end
