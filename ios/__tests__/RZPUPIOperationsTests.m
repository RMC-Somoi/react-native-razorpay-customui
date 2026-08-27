#import <XCTest/XCTest.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../upi/RZPUPIOperations.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPUPIOperationsTests : XCTestCase
@end

@implementation RZPUPIOperationsTests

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
  RZPUPIOperations *operations = [[RZPUPIOperations alloc]
      initWithSDKOwner:owner
      timeoutScheduler:^dispatch_block_t(__unused NSTimeInterval delay,
                                          __unused dispatch_block_t action) {
        return ^{
        };
      }
      timeout:10];
  return [[RZPOperationDispatcher alloc] initWithHandlers:operations.handlers];
}

- (void)testValidateVPAResolvesValidityEnvelopeAndClosesSDK
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.nonInteractiveVPAData = @{ @"entity" : @"vpa", @"username" : @"test" };
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"upi.validateVpa.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"vpa\":\"valid@upi\"}"
                         target:target];

  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;
  NSDictionary *envelope = [self JSONObjectFromTarget:target];
  XCTAssertEqualObjects(SDK.lastVPA, @"valid@upi");
  XCTAssertEqualObjects(envelope[@"isValid"], @YES);
  XCTAssertEqualObjects(envelope[@"data"], factory.nonInteractiveVPAData);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertEqual(target.settlementCount, 1);
}

- (void)testValidateVPAFailureCallbackResolvesInvalidEnvelope
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.nonInteractiveVPAFailure = YES;
  factory.nonInteractiveVPAFailureData = @{ @"reason" : @"invalid" };
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"upi.validateVpa.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"vpa\":\"bad@upi\"}"
                         target:target];

  NSDictionary *envelope = [self JSONObjectFromTarget:target];
  XCTAssertEqualObjects(envelope[@"isValid"], @NO);
  XCTAssertEqualObjects(envelope[@"data"][@"reason"], @"invalid");
  XCTAssertNil(target.error);
  XCTAssertEqual(target.settlementCount, 1);
}

@end
