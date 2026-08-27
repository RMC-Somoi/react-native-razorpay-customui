#import <XCTest/XCTest.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../wallets/RZPWalletOperations.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPWalletOperationsTests : XCTestCase
@end

@implementation RZPWalletOperationsTests

- (NSDictionary<NSString *, id> *)JSONObjectFromTarget:(RZPRecordingSettlementTarget *)target
{
  NSData *data = [target.value dataUsingEncoding:NSUTF8StringEncoding];
  return [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
}

- (RZPWalletTestContext *)context
{
  UIViewController *presenter = [UIViewController new];
  (void)presenter.view;
  return [self contextWithPresenterProvider:^UIViewController *_Nullable {
    return presenter;
  }];
}

- (RZPWalletTestContext *)contextWithPresenterProvider:(UIViewController *_Nullable (^)(void))presenterProvider
{
  RZPWalletTestContext *context = [RZPWalletTestContext new];
  context.factory = [RZPFakeRazorpaySDKFactory new];
  context.owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:presenterProvider
      factory:context.factory];
  __weak RZPRazorpaySDKOwner *weakOwner = context.owner;
  context.coordinator = [[RZPInteractiveOperationCoordinator alloc]
      initWithTerminalCleanup:^{
        [weakOwner releaseInteractiveSDK];
      }];
  RZPWalletOperations *wallets = [[RZPWalletOperations alloc]
      initWithSDKOwner:context.owner
      interactiveOperations:context.coordinator
               registry:[RZPNativePluginRegistry new]];
  context.dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:wallets.handlers];
  return context;
}

- (void)dispatchOptions:(NSDictionary<NSString *, id> *)options
                 target:(RZPRecordingSettlementTarget *)target
                context:(RZPWalletTestContext *)context
{
  NSDictionary *payload = @{ @"keyId" : @"rzp_test_fixture", @"options" : options };
  NSData *data = [NSJSONSerialization dataWithJSONObject:payload options:0 error:nil];
  NSString *json = [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
  [context.dispatcher dispatchOperation:@"wallets.payWithCred.v1"
                            payloadJson:json
                                 target:target];
}

- (void)testPayWithCredResolvesIOSPaymentEnvelopeAndCleansUpOnce
{
  RZPWalletTestContext *context = [self context];
  context.factory.interactiveCredSuccessData = @{
    @"razorpay_payment_id" : @"pay_cred",
    @"razorpay_order_id" : @"order_cred",
    @"razorpay_signature" : @"signature_cred",
    @"contact" : @"9000000000",
  };
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [self dispatchOptions:@{ @"amount" : @"100", @"currency" : @"INR" }
                 target:target
                context:context];

  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  NSDictionary *envelope = [self JSONObjectFromTarget:target];
  XCTAssertEqualObjects(SDK.credOptions[@"amount"], @"100");
  XCTAssertEqualObjects(envelope[@"paymentId"], @"pay_cred");
  XCTAssertEqualObjects(envelope[@"orderId"], @"order_cred");
  XCTAssertEqualObjects(envelope[@"signature"], @"signature_cred");
  XCTAssertNil(envelope[@"data"][@"razorpay_signature"]);
  XCTAssertNil(envelope[@"data"][@"contact"]);
  XCTAssertEqual(SDK.credPaymentCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertEqual(target.settlementCount, 1);
}

- (void)testPayWithCredRejectsBusyAndIgnoresLateCallbackAfterFailure
{
  RZPWalletTestContext *context = [self context];
  context.factory.interactiveCredHold = YES;
  RZPRecordingSettlementTarget *first = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"amount" : @"100" } target:first context:context];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  void (^lateSuccess)(id _Nullable) = SDK.credSuccess;

  RZPRecordingSettlementTarget *busy = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"amount" : @"200" } target:busy context:context];
  XCTAssertEqualObjects(busy.error.code, @"E_BUSY");
  XCTAssertEqual(context.factory.instances.count, 1);

  SDK.credFailure(@"card=4111111111111111&vpa=user@upi&otp=123456");
  lateSuccess(@{ @"razorpay_payment_id" : @"pay_late" });

  XCTAssertEqualObjects(first.error.code, @"E_PAYMENT_FAILED");
  XCTAssertEqualObjects(first.error.message, @"Razorpay CRED payment failed.");
  XCTAssertNil(first.error.details);
  XCTAssertEqual(first.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
}

- (void)testPayWithCredAcquisitionFailureAfterClaimRunsCoordinatorCleanup
{
  RZPWalletTestContext *context = [self contextWithPresenterProvider:^UIViewController *_Nullable {
    return nil;
  }];
  RZPRecordingSettlementTarget *failed = [RZPRecordingSettlementTarget new];

  [self dispatchOptions:@{ @"amount" : @"100" } target:failed context:context];

  XCTAssertEqualObjects(failed.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(failed.settlementCount, 1);
  XCTAssertFalse(context.coordinator.hasActiveOperation);
  XCTAssertEqual(context.factory.instances.count, 0);

  RZPRecordingSettlementTarget *next = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"amount" : @"200" } target:next context:context];
  XCTAssertEqualObjects(next.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(next.settlementCount, 1);
}

- (void)testPayWithCredRejectsInvalidSuccessEnvelope
{
  RZPWalletTestContext *context = [self context];
  context.factory.interactiveCredSuccessData = @{ @"status" : @"success" };
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [self dispatchOptions:@{ @"amount" : @"100" } target:target context:context];

  XCTAssertEqualObjects(target.error.code, @"E_SDK");
  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertEqual(context.factory.instances.firstObject.closeCount, 1);
}

- (void)testPayWithCredHandlesMalformedSDKSuccessDataWithoutException
{
  RZPWalletTestContext *context = [self context];
  context.factory.interactiveCredHold = YES;
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"amount" : @"100" } target:target context:context];

  XCTAssertNoThrow(context.factory.instances.firstObject.credSuccess(@"malformed"));
  XCTAssertEqualObjects(target.error.code, @"E_SDK");
  XCTAssertEqual(target.settlementCount, 1);
}

@end
