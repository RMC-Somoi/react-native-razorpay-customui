#import <XCTest/XCTest.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../payments/cards/RZPCardOTPOperations.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPRazorpayPaymentDelegate (CardOTPFixtures)
- (void)onPaymentSuccess:(id)paymentID andData:(id)response;
- (void)onPaymentError:(int32_t)code
           description:(id)description
               andData:(id)response;
@end

@interface RZPCardOTPTestContext : NSObject
@property (nonatomic, strong) RZPFakeRazorpaySDKFactory *factory;
@property (nonatomic, strong) RZPRazorpaySDKOwner *owner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *coordinator;
@property (nonatomic, strong) RZPOperationDispatcher *dispatcher;
@end

@implementation RZPCardOTPTestContext
@end

@interface RZPCardOTPOperationsTests : XCTestCase
@end

@implementation RZPCardOTPOperationsTests

- (RZPCardOTPTestContext *)context
{
  UIViewController *presenter = [UIViewController new];
  (void)presenter.view;
  RZPCardOTPTestContext *context = [RZPCardOTPTestContext new];
  context.factory = [RZPFakeRazorpaySDKFactory new];
  context.owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:context.factory];
  __weak RZPRazorpaySDKOwner *weakOwner = context.owner;
  context.coordinator = [[RZPInteractiveOperationCoordinator alloc]
      initWithTerminalCleanup:^{
        [weakOwner releaseInteractiveSDK];
      }];
  RZPCardOTPOperations *cards = [[RZPCardOTPOperations alloc]
      initWithSDKOwner:context.owner
      interactiveOperations:context.coordinator];
  context.dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:cards.handlers];
  return context;
}

- (void)dispatchOperation:(NSString *)operation
                  payload:(NSDictionary<NSString *, id> *)payload
                   target:(RZPRecordingSettlementTarget *)target
                  context:(RZPCardOTPTestContext *)context
{
  NSData *data = [NSJSONSerialization dataWithJSONObject:payload options:0 error:nil];
  NSString *json = [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
  [context.dispatcher dispatchOperation:operation payloadJson:json target:target];
}

- (NSDictionary<NSString *, id> *)JSONObjectFromTarget:(RZPRecordingSettlementTarget *)target
{
  return [NSJSONSerialization JSONObjectWithData:[target.value dataUsingEncoding:NSUTF8StringEncoding]
                                         options:0
                                           error:nil];
}

- (NSDictionary<NSString *, id> *)contractFixtureNamed:(NSString *)name
{
  NSString *testDirectory = [[NSString stringWithUTF8String:__FILE__] stringByDeletingLastPathComponent];
  NSString *path = [[testDirectory stringByAppendingPathComponent:@"Fixtures"]
      stringByAppendingPathComponent:name];
  NSData *data = [NSData dataWithContentsOfFile:path];
  XCTAssertNotNil(data, @"Missing contract fixture: %@", path);
  NSDictionary *fixture = [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
  XCTAssertNotNil(fixture, @"Malformed contract fixture: %@", path);
  return fixture;
}

- (void)beginEligibleFlowWithContext:(RZPCardOTPTestContext *)context
                              target:(RZPRecordingSettlementTarget *)target
{
  NSDictionary *options = @{
    @"amount" : @"10000",
    @"currency" : @"INR",
    @"method" : @"card",
    @"card[number]" : @"4111111111111111",
  };
  [self dispatchOperation:@"cards.otp.checkEligibility.v1"
                  payload:@{ @"keyId" : @"rzp_test_fixture", @"options" : options }
                   target:target
                  context:context];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.lastObject;
  XCTAssertEqualObjects(SDK.cardFlowOptions, options);
  SDK.cardFlowCallback(YES);
}

- (void)testEligibilityDataResendAndSubmitSettleThroughOneInteractiveFlow
{
  RZPCardOTPTestContext *context = [self context];
  RZPRecordingSettlementTarget *eligibility = [RZPRecordingSettlementTarget new];

  [self beginEligibleFlowWithContext:context target:eligibility];

  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  XCTAssertEqualObjects([self JSONObjectFromTarget:eligibility][@"eligible"], @YES);
  XCTAssertEqual(eligibility.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 0);
  XCTAssertTrue(context.coordinator.hasActiveOperation);

  RZPRecordingSettlementTarget *data = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:data context:context];
  SDK.cardOTPDataResponse(YES);
  XCTAssertEqualObjects([self JSONObjectFromTarget:data][@"available"], @YES);

  RZPRecordingSettlementTarget *resend = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.resend.v1" payload:@{} target:resend context:context];
  SDK.resendOTPResponse(YES);
  XCTAssertEqualObjects([self JSONObjectFromTarget:resend][@"resent"], @YES);

  RZPRecordingSettlementTarget *submit = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.submit.v1"
                  payload:@{ @"otp" : @"123456" }
                   target:submit
                  context:context];
  WKWebView *webView = SDK.webView;
  XCTAssertEqualObjects(SDK.submittedOTP, @"123456");
  XCTAssertEqual(SDK.submitOTPCount, 1);
  XCTAssertEqual(submit.settlementCount, 0);
  RZPRazorpayPaymentDelegate *delegate = SDK.paymentDelegate;

  [delegate onPaymentSuccess:@"pay_otp_fixture"
                     andData:@{
                       @"razorpay_order_id" : @"order_fixture",
                       @"razorpay_signature" : @"signature_fixture",
                       @"otp" : @"123456",
                       @"contact" : @"9000000000",
                     }];

  NSDictionary *envelope = [self JSONObjectFromTarget:submit];
  XCTAssertEqualObjects(envelope[@"paymentId"], @"pay_otp_fixture");
  XCTAssertEqualObjects(envelope[@"orderId"], @"order_fixture");
  XCTAssertEqualObjects(envelope[@"signature"], @"signature_fixture");
  XCTAssertNil(envelope[@"data"][@"otp"]);
  XCTAssertNil(envelope[@"data"][@"contact"]);
  XCTAssertEqual(submit.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertNil(webView.superview);
  XCTAssertFalse(context.coordinator.hasActiveOperation);
}

- (void)testInvalidOrderingRejectsPredictably
{
  RZPCardOTPTestContext *context = [self context];
  for (NSString *operation in @[
         @"cards.otp.getData.v1",
         @"cards.otp.submit.v1",
         @"cards.otp.resend.v1",
         @"cards.otp.redirect.v1",
         @"cards.otp.cancel.v1",
       ]) {
    RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
    NSDictionary *payload = [operation isEqualToString:@"cards.otp.submit.v1"]
        ? @{ @"otp" : @"123456" }
        : @{};
    [self dispatchOperation:operation payload:payload target:target context:context];
    XCTAssertEqualObjects(target.error.code, @"E_INVALID_STATE", @"operation: %@", operation);
    XCTAssertEqual(target.settlementCount, 1);
  }

  RZPRecordingSettlementTarget *missingOTP = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.submit.v1" payload:@{} target:missingOTP context:context];
  XCTAssertEqualObjects(missingOTP.error.code, @"E_INVALID_ARGUMENT");
}

- (void)testCancellationClosesActiveFlowAndAllowsNextFlow
{
  RZPCardOTPTestContext *context = [self context];
  RZPRecordingSettlementTarget *eligibility = [RZPRecordingSettlementTarget new];
  [self beginEligibleFlowWithContext:context target:eligibility];
  RZPFakeRazorpaySDK *firstSDK = context.factory.instances.firstObject;

  RZPRecordingSettlementTarget *cancel = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.cancel.v1" payload:@{} target:cancel context:context];

  XCTAssertEqualObjects([self JSONObjectFromTarget:cancel],
                        [self contractFixtureNamed:@"card-otp-cancel.ios.json"]);
  XCTAssertEqual(firstSDK.userCancelledPaymentCount, 1);
  XCTAssertEqual(firstSDK.closeCount, 1);
  XCTAssertFalse(context.coordinator.hasActiveOperation);

  RZPRecordingSettlementTarget *next = [RZPRecordingSettlementTarget new];
  [self beginEligibleFlowWithContext:context target:next];
  XCTAssertEqual(context.factory.instances.count, 2);
  XCTAssertEqualObjects([self JSONObjectFromTarget:next][@"eligible"], @YES);
}

- (void)testRedirectUsesExactTerminalPaymentEnvelope
{
  RZPCardOTPTestContext *context = [self context];
  [self beginEligibleFlowWithContext:context
                              target:[RZPRecordingSettlementTarget new]];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  RZPRecordingSettlementTarget *data = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:data context:context];
  SDK.cardOTPDataResponse(YES);

  RZPRecordingSettlementTarget *redirect = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.redirect.v1"
                  payload:@{}
                   target:redirect
                  context:context];
  XCTAssertEqual(SDK.redirectToBankPageCount, 1);
  [SDK.paymentDelegate onPaymentSuccess:@"pay_redirect_fixture"
                                andData:@{
                                  @"razorpay_order_id" : @"order_redirect_fixture",
                                  @"razorpay_signature" : @"signature_redirect_fixture",
                                  @"method" : @"card",
                                  @"otp" : @"123456",
                                }];

  XCTAssertEqualObjects([self JSONObjectFromTarget:redirect],
                        [self contractFixtureNamed:@"card-otp-redirect-success.ios.json"]);
  XCTAssertEqual(redirect.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
}

- (void)testLateEligibilityFromFlowACannotMutateFlowB
{
  RZPCardOTPTestContext *context = [self context];
  NSDictionary *payload = @{
    @"keyId" : @"rzp_test_fixture",
    @"options" : @{ @"method" : @"card" },
  };
  RZPRecordingSettlementTarget *flowA = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.checkEligibility.v1"
                  payload:payload
                   target:flowA
                  context:context];
  void (^callbackA)(BOOL) = context.factory.instances.firstObject.cardFlowCallback;
  [self dispatchOperation:@"cards.otp.cancel.v1"
                  payload:@{}
                   target:[RZPRecordingSettlementTarget new]
                  context:context];

  RZPRecordingSettlementTarget *flowB = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.checkEligibility.v1"
                  payload:payload
                   target:flowB
                  context:context];
  void (^callbackB)(BOOL) = context.factory.instances.lastObject.cardFlowCallback;
  callbackA(YES);
  XCTAssertEqual(flowB.settlementCount, 0);
  callbackB(YES);

  XCTAssertEqual(flowA.settlementCount, 1);
  XCTAssertEqualObjects(flowA.error.code, @"E_CANCELLED");
  XCTAssertEqualObjects([self JSONObjectFromTarget:flowB][@"eligible"], @YES);
}

- (void)testLateStepAndPaymentCallbacksFromFlowACannotSettleFlowB
{
  RZPCardOTPTestContext *context = [self context];
  [self beginEligibleFlowWithContext:context target:[RZPRecordingSettlementTarget new]];
  RZPFakeRazorpaySDK *SDKA = context.factory.instances.firstObject;
  RZPRecordingSettlementTarget *dataA = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:dataA context:context];
  void (^dataCallbackA)(BOOL) = SDKA.cardOTPDataResponse;
  [self dispatchOperation:@"cards.otp.cancel.v1"
                  payload:@{}
                   target:[RZPRecordingSettlementTarget new]
                  context:context];

  [self beginEligibleFlowWithContext:context target:[RZPRecordingSettlementTarget new]];
  RZPFakeRazorpaySDK *SDKB = context.factory.instances.lastObject;
  RZPRecordingSettlementTarget *dataB = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:dataB context:context];
  void (^dataCallbackB)(BOOL) = SDKB.cardOTPDataResponse;
  dataCallbackA(YES);
  XCTAssertEqual(dataB.settlementCount, 0);
  dataCallbackB(YES);

  RZPRecordingSettlementTarget *submitB = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.submit.v1"
                  payload:@{ @"otp" : @"123456" }
                   target:submitB
                  context:context];
  RZPRazorpayPaymentDelegate *delegateB = SDKB.paymentDelegate;
  [self dispatchOperation:@"cards.otp.cancel.v1"
                  payload:@{}
                   target:[RZPRecordingSettlementTarget new]
                  context:context];

  [self beginEligibleFlowWithContext:context target:[RZPRecordingSettlementTarget new]];
  RZPFakeRazorpaySDK *SDKC = context.factory.instances.lastObject;
  RZPRecordingSettlementTarget *dataC = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:dataC context:context];
  SDKC.cardOTPDataResponse(YES);
  RZPRecordingSettlementTarget *submitC = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.submit.v1"
                  payload:@{ @"otp" : @"654321" }
                   target:submitC
                  context:context];
  RZPRazorpayPaymentDelegate *delegateC = SDKC.paymentDelegate;

  [delegateB onPaymentSuccess:@"pay_stale" andData:@{}];
  XCTAssertEqual(submitC.settlementCount, 0);
  [delegateC onPaymentSuccess:@"pay_current" andData:@{ @"method" : @"card" }];

  XCTAssertEqualObjects(dataA.error.code, @"E_CANCELLED");
  XCTAssertEqualObjects([self JSONObjectFromTarget:dataB][@"available"], @YES);
  XCTAssertEqualObjects(submitB.error.code, @"E_CANCELLED");
  XCTAssertEqualObjects([self JSONObjectFromTarget:submitC][@"paymentId"], @"pay_current");
}

- (void)testDuplicateAndPostTeardownCallbacksAreIgnored
{
  RZPCardOTPTestContext *context = [self context];
  RZPRecordingSettlementTarget *eligibility = [RZPRecordingSettlementTarget new];
  NSDictionary *payload = @{
    @"keyId" : @"rzp_test_fixture",
    @"options" : @{ @"method" : @"card" },
  };
  [self dispatchOperation:@"cards.otp.checkEligibility.v1"
                  payload:payload
                   target:eligibility
                  context:context];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  void (^eligibilityCallback)(BOOL) = SDK.cardFlowCallback;
  eligibilityCallback(YES);
  eligibilityCallback(NO);
  XCTAssertEqual(eligibility.settlementCount, 1);

  RZPRecordingSettlementTarget *data = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:data context:context];
  void (^dataCallback)(BOOL) = SDK.cardOTPDataResponse;
  [context.coordinator invalidate];
  dataCallback(YES);
  dataCallback(NO);

  XCTAssertEqualObjects(data.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(data.settlementCount, 1);
  XCTAssertFalse(context.coordinator.hasActiveOperation);
}

- (void)testHostTeardownRejectsPendingSubmitAndReleasesSDK
{
  RZPCardOTPTestContext *context = [self context];
  RZPRecordingSettlementTarget *eligibility = [RZPRecordingSettlementTarget new];
  [self beginEligibleFlowWithContext:context target:eligibility];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;

  RZPRecordingSettlementTarget *data = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:data context:context];
  SDK.cardOTPDataResponse(YES);

  RZPRecordingSettlementTarget *submit = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.submit.v1"
                  payload:@{ @"otp" : @"123456" }
                   target:submit
                  context:context];

  [context.coordinator hostDidDisappear];

  XCTAssertEqualObjects(submit.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(submit.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertFalse(context.coordinator.hasActiveOperation);
}

- (void)testSubmitAcceptsValidAliasFromMalformedCallbackIDAndFiltersMalformedFailureData
{
  RZPCardOTPTestContext *context = [self context];
  [self beginEligibleFlowWithContext:context target:[RZPRecordingSettlementTarget new]];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  RZPRecordingSettlementTarget *data = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:data context:context];
  SDK.cardOTPDataResponse(YES);
  RZPRecordingSettlementTarget *submit = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.submit.v1"
                  payload:@{ @"otp" : @"123456" }
                   target:submit
                  context:context];

  XCTAssertNoThrow([SDK.paymentDelegate onPaymentSuccess:NSNull.null
                                                  andData:@{ @"payment_id" : @"pay_alias" }]);
  XCTAssertEqualObjects([self JSONObjectFromTarget:submit][@"paymentId"], @"pay_alias");

  RZPCardOTPTestContext *failureContext = [self context];
  [self beginEligibleFlowWithContext:failureContext
                              target:[RZPRecordingSettlementTarget new]];
  RZPFakeRazorpaySDK *failureSDK = failureContext.factory.instances.firstObject;
  data = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1"
                  payload:@{}
                   target:data
                  context:failureContext];
  failureSDK.cardOTPDataResponse(YES);
  RZPRecordingSettlementTarget *failedSubmit = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.submit.v1"
                  payload:@{ @"otp" : @"654321" }
                   target:failedSubmit
                  context:failureContext];
  XCTAssertNoThrow([failureSDK.paymentDelegate onPaymentError:5
                                                   description:@[]
                                                       andData:@42]);
  XCTAssertEqualObjects(failedSubmit.error.details[@"data"], @{});
}

- (void)testHostTeardownRejectsPendingStepCallback
{
  RZPCardOTPTestContext *context = [self context];
  RZPRecordingSettlementTarget *eligibility = [RZPRecordingSettlementTarget new];
  [self beginEligibleFlowWithContext:context target:eligibility];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;

  RZPRecordingSettlementTarget *data = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:data context:context];

  [context.coordinator hostDidDisappear];

  XCTAssertEqualObjects(data.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(data.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertFalse(context.coordinator.hasActiveOperation);
}

- (void)testIneligibleFlowClosesWithoutLeavingBusyState
{
  RZPCardOTPTestContext *context = [self context];
  RZPRecordingSettlementTarget *eligibility = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.checkEligibility.v1"
                  payload:@{ @"keyId" : @"rzp_test_fixture", @"options" : @{ @"method" : @"card" } }
                   target:eligibility
                  context:context];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;

  SDK.cardFlowCallback(NO);

  XCTAssertEqualObjects([self JSONObjectFromTarget:eligibility][@"eligible"], @NO);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertFalse(context.coordinator.hasActiveOperation);
}

- (void)testSubmitExceptionRejectsWithoutEchoingOTP
{
  RZPCardOTPTestContext *context = [self context];
  context.factory.interactiveSubmitOTPThrows = YES;
  RZPRecordingSettlementTarget *eligibility = [RZPRecordingSettlementTarget new];
  [self beginEligibleFlowWithContext:context target:eligibility];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;

  RZPRecordingSettlementTarget *data = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.getData.v1" payload:@{} target:data context:context];
  SDK.cardOTPDataResponse(YES);

  RZPRecordingSettlementTarget *submit = [RZPRecordingSettlementTarget new];
  [self dispatchOperation:@"cards.otp.submit.v1"
                  payload:@{ @"otp" : @"123456" }
                   target:submit
                  context:context];

  XCTAssertEqualObjects(submit.error.code, @"E_SDK");
  XCTAssertFalse([submit.error.message containsString:@"123456"]);
  XCTAssertEqual(submit.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 0);
}

@end
