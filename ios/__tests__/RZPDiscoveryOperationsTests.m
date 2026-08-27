#import <XCTest/XCTest.h>

#import "../discovery/RZPDiscoveryOperations.h"
#import "../dispatch/RZPOperationDispatcher.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPDiscoveryOperationsTests : XCTestCase
@end

@implementation RZPDiscoveryOperationsTests

- (NSDictionary<NSString *, id> *)JSONObjectFromTarget:(RZPRecordingSettlementTarget *)target
{
  NSData *data = [target.value dataUsingEncoding:NSUTF8StringEncoding];
  return [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
}

- (RZPOperationDispatcher *)dispatcherWithFactory:(RZPFakeRazorpaySDKFactory *)factory
                                    timeoutAction:(dispatch_block_t _Nullable *_Nullable)timeoutAction
{
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return nil;
      }
      factory:factory];
  RZPOperationTimeoutScheduler scheduler = ^dispatch_block_t(
      __unused NSTimeInterval delay,
      dispatch_block_t action) {
    if (timeoutAction != nil) {
      *timeoutAction = [action copy];
    }
    return ^{
      if (timeoutAction != nil) {
        *timeoutAction = nil;
      }
    };
  };
  RZPDiscoveryOperations *operations = [[RZPDiscoveryOperations alloc]
      initWithSDKOwner:owner
               factory:factory
      timeoutScheduler:scheduler
               timeout:10];
  return [[RZPOperationDispatcher alloc] initWithHandlers:operations.handlers];
}

- (void)testPaymentMethodsForwardOptionsAndPreserveUnknownFields
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.nonInteractivePaymentMethods = @{
    @"card" : @YES,
    @"new_method" : @{ @"enabled" : @YES },
  };
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory timeoutAction:nil];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"paymentMethods.get.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"currency\":\"INR\"}"
                         target:target];

  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;
  XCTAssertEqualObjects(SDK.lastPaymentMethodOptions, (@{ @"currency" : @"INR" }));
  XCTAssertEqualObjects([self JSONObjectFromTarget:target], factory.nonInteractivePaymentMethods);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertEqual(target.settlementCount, 1);
}

- (void)testRecurringUPIAppsReturnPinnedFlatDictionaryShape
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.UPIApps = @[
    @{ @"appName" : @"PhonePe", @"uriScheme" : @"phonepe", @"shortcode" : @"phonepe" },
  ];
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory timeoutAction:nil];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"upi.getApps.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"recurring\":true}"
                         target:target];

  NSData *data = [target.value dataUsingEncoding:NSUTF8StringEncoding];
  NSArray<NSDictionary<NSString *, id> *> *apps =
      [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
  XCTAssertTrue(factory.lastUPIRecurring);
  XCTAssertEqualObjects(apps, factory.UPIApps);
  XCTAssertEqual(target.settlementCount, 1);
}

- (void)testCardValidationIncludesNetworkMetadataAndClosesSDK
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.nonInteractiveCardValid = YES;
  factory.nonInteractiveCardNetwork = @"visa";
  factory.nonInteractiveCardNetworkLength = 16;
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory timeoutAction:nil];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"cards.validate.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"cardNumber\":\"4111111111111111\"}"
                         target:target];

  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;
  NSDictionary<NSString *, id> *validation = [self JSONObjectFromTarget:target];
  XCTAssertEqualObjects(validation[@"isValid"], @YES);
  XCTAssertEqualObjects(validation[@"network"], @"visa");
  XCTAssertEqualObjects(validation[@"expectedLength"], @16);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertEqual(target.settlementCount, 1);
}

- (void)testTimedOutPaymentMethodsRejectOnceAndIgnoreLateCallback
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.holdNonInteractivePaymentMethods = YES;
  __block dispatch_block_t timeoutAction = nil;
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory
                                                     timeoutAction:&timeoutAction];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"paymentMethods.get.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\"}"
                         target:target];
  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;
  void (^lateSuccess)(NSDictionary<NSString *, id> *) = SDK.paymentMethodsSuccess;
  timeoutAction();
  lateSuccess(@{});

  XCTAssertEqualObjects(target.error.code, @"E_SDK");
  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
}

- (void)testInvalidFieldsRejectWithoutCreatingSDK
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory timeoutAction:nil];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"cards.validate.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"cardNumber\":\"\"}"
                         target:target];

  XCTAssertEqualObjects(target.error.code, @"E_INVALID_ARGUMENT");
  XCTAssertEqual(factory.instances.count, 0);
  XCTAssertEqual(target.settlementCount, 1);
}

@end
