#import <XCTest/XCTest.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../recommendations/RZPRecommendationOperations.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPRecommendationOperationsTests : XCTestCase
@end

@implementation RZPRecommendationOperationsTests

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
  RZPRecommendationOperations *operations = [[RZPRecommendationOperations alloc]
      initWithSDKOwner:owner
      timeoutScheduler:^dispatch_block_t(__unused NSTimeInterval delay,
                                          __unused dispatch_block_t action) {
        return ^{
        };
      }
      timeout:10];
  return [[RZPOperationDispatcher alloc] initWithHandlers:operations.handlers];
}

- (void)testRecommendationsWrapSDKDataAndCloseSDK
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.nonInteractiveRecommendations = @{ @"instrument" : @{ @"method" : @"upi" } };
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"recommendations.get.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"options\":{\"amount\":\"100\"}}"
                         target:target];

  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;
  NSDictionary *envelope = [self JSONObjectFromTarget:target];
  XCTAssertEqualObjects(SDK.lastRecommendationOptions, (@{ @"amount" : @"100" }));
  XCTAssertEqualObjects(envelope[@"data"], factory.nonInteractiveRecommendations);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertEqual(target.settlementCount, 1);
}

@end
