#import <XCTest/XCTest.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../payments/RZPPaymentOperations.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPRazorpayPaymentDelegate (PaymentOperationFixtures)
- (void)onPaymentSuccess:(id)paymentID andData:(id)response;
- (void)onPaymentError:(int32_t)code
           description:(id)description
               andData:(id)response;
@end

@interface RZPPaymentTestContext : NSObject
@property (nonatomic, strong) RZPFakeRazorpaySDKFactory *factory;
@property (nonatomic, strong) RZPRazorpaySDKOwner *owner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *coordinator;
@property (nonatomic, strong) RZPOperationDispatcher *dispatcher;
@end

@implementation RZPPaymentTestContext
@end

@interface RZPPaymentOperationsTests : XCTestCase
@end

@implementation RZPPaymentOperationsTests

- (RZPPaymentTestContext *)context
{
  UIViewController *presenter = [UIViewController new];
  (void)presenter.view;
  RZPPaymentTestContext *context = [RZPPaymentTestContext new];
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
  RZPPaymentOperations *payments = [[RZPPaymentOperations alloc]
      initWithSDKOwner:context.owner
      interactiveOperations:context.coordinator];
  context.dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:payments.handlers];
  return context;
}

- (void)dispatchOptions:(NSDictionary<NSString *, id> *)options
                 target:(RZPRecordingSettlementTarget *)target
                context:(RZPPaymentTestContext *)context
{
  NSDictionary *payload = @{ @"keyId" : @"rzp_test_fixture", @"options" : options };
  NSData *data = [NSJSONSerialization dataWithJSONObject:payload options:0 error:nil];
  NSString *json = [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
  [context.dispatcher dispatchOperation:@"payments.submit.v1"
                            payloadJson:json
                                 target:target];
}

- (void)testForwardsDirectCustomUIAndRecurringOptionsToAuthorize
{
  RZPPaymentTestContext *context = [self context];
  NSDictionary *options = @{
    @"amount" : @"12500",
    @"currency" : @"INR",
    @"order_id" : @"order_fixture",
    @"method" : @"upi",
    @"_[flow]" : @"intent",
    @"upi_app_package_name" : @"phonepe",
    @"customer_id" : @"cust_fixture",
    @"recurring" : @YES,
  };
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [self dispatchOptions:options target:target context:context];

  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  XCTAssertEqualObjects(SDK.authorizedOptions, options);
  XCTAssertEqual(SDK.authorizeCount, 1);
  XCTAssertEqual(target.settlementCount, 0);
  XCTAssertNotNil(SDK.webView.superview);
}

- (void)testBuildsExactCompletionEnvelopeAndCleansUpOnce
{
  RZPPaymentTestContext *context = [self context];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"card" } target:target context:context];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  RZPRazorpayPaymentDelegate *delegate = SDK.paymentDelegate;
  WKWebView *webView = SDK.webView;

  [delegate onPaymentSuccess:@"pay_fixture"
                     andData:@{
                       @"razorpay_order_id" : @"order_fixture",
                       @"razorpay_signature" : @"signature_fixture",
                       @"method" : @"card",
                       @"contact" : @"9000000000",
                     }];
  [delegate onPaymentError:5 description:@"late failure" andData:@{}];

  NSDictionary *envelope = [NSJSONSerialization
      JSONObjectWithData:[target.value dataUsingEncoding:NSUTF8StringEncoding]
                 options:0
                   error:nil];
  XCTAssertEqualObjects(envelope[@"paymentId"], @"pay_fixture");
  XCTAssertEqualObjects(envelope[@"orderId"], @"order_fixture");
  XCTAssertEqualObjects(envelope[@"signature"], @"signature_fixture");
  XCTAssertEqualObjects(envelope[@"data"][@"method"], @"card");
  XCTAssertNil(envelope[@"data"][@"contact"]);
  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertNil(target.error);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertNil(webView.superview);
}

- (void)testMapsCancellationAndRedactsStructuredFailureDetails
{
  RZPPaymentTestContext *context = [self context];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"upi" } target:target context:context];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;

  [SDK.paymentDelegate onPaymentError:0
                          description:@"Payment cancelled"
                              andData:@{
                                @"email" : @"customer@example.com",
                                @"reason" : @"dismissed",
                                @"nested" : @{ @"token" : @"secret", @"visible" : @YES },
                              }];

  XCTAssertEqualObjects(target.error.code, @"E_CANCELLED");
  XCTAssertEqualObjects(target.error.details[@"sdkCode"], @0);
  NSDictionary *data = target.error.details[@"data"];
  XCTAssertEqualObjects(data[@"reason"], @"dismissed");
  XCTAssertNil(data[@"email"]);
  XCTAssertNil(data[@"nested"]);
  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
}

- (void)testMapsPaymentFailureAndRejectsInvalidSuccessOrRequestEnvelopes
{
  RZPPaymentTestContext *context = [self context];
  RZPRecordingSettlementTarget *failed = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"netbanking", @"bank" : @"HDFC" }
                 target:failed
                context:context];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  [SDK.paymentDelegate onPaymentError:5
                          description:@"bank declined"
                              andData:@{ @"reason" : @"declined" }];
  XCTAssertEqualObjects(failed.error.code, @"E_PAYMENT_FAILED");
  XCTAssertEqualObjects(failed.error.details[@"data"][@"reason"], @"declined");

  RZPRecordingSettlementTarget *invalidSuccess = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"upi" }
                 target:invalidSuccess
                context:context];
  RZPFakeRazorpaySDK *invalidSDK = context.factory.instances.lastObject;
  [invalidSDK.paymentDelegate onPaymentSuccess:@"" andData:@{}];
  XCTAssertEqualObjects(invalidSuccess.error.code, @"E_SDK");
  XCTAssertEqual(invalidSuccess.settlementCount, 1);

  RZPRecordingSettlementTarget *invalidRequest = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"payments.submit.v1"
                            payloadJson:@"{\"keyId\":\"rzp_test_fixture\"}"
                                 target:invalidRequest];
  XCTAssertEqualObjects(invalidRequest.error.code, @"E_INVALID_ARGUMENT");
  XCTAssertEqual(context.factory.instances.count, 2);
}

- (void)testMalformedCallbackObjectsNeverThrowAndSettleOnce
{
  RZPPaymentTestContext *context = [self context];
  RZPRecordingSettlementTarget *success = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"upi" } target:success context:context];
  RZPRazorpayPaymentDelegate *delegate = context.factory.instances.lastObject.paymentDelegate;

  XCTAssertNoThrow([delegate onPaymentSuccess:@"pay_fixture" andData:NSNull.null]);
  NSDictionary *envelope = [NSJSONSerialization
      JSONObjectWithData:[success.value dataUsingEncoding:NSUTF8StringEncoding]
                 options:0
                   error:nil];
  XCTAssertEqualObjects(envelope, @{ @"paymentId" : @"pay_fixture", @"data" : @{} });
  XCTAssertEqual(success.settlementCount, 1);

  RZPRecordingSettlementTarget *alias = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"upi" } target:alias context:context];
  delegate = context.factory.instances.lastObject.paymentDelegate;
  XCTAssertNoThrow([delegate onPaymentSuccess:@[]
                                      andData:@{ @"razorpay_payment_id" : @"pay_alias" }]);
  envelope = [NSJSONSerialization
      JSONObjectWithData:[alias.value dataUsingEncoding:NSUTF8StringEncoding]
                 options:0
                   error:nil];
  XCTAssertEqualObjects(envelope[@"paymentId"], @"pay_alias");

  RZPRecordingSettlementTarget *failure = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"card" } target:failure context:context];
  delegate = context.factory.instances.lastObject.paymentDelegate;
  XCTAssertNoThrow([delegate onPaymentError:5 description:@7 andData:@"malformed"]);
  XCTAssertEqualObjects(failure.error.code, @"E_PAYMENT_FAILED");
  XCTAssertEqualObjects(failure.error.details[@"data"], @{});
  XCTAssertEqual(failure.settlementCount, 1);
}

- (void)testRejectsConcurrentPaymentAndAllowsNextAfterTerminalCallback
{
  RZPPaymentTestContext *context = [self context];
  RZPRecordingSettlementTarget *first = [RZPRecordingSettlementTarget new];
  RZPRecordingSettlementTarget *busy = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"wallet", @"wallet" : @"payzapp" }
                 target:first
                context:context];
  RZPFakeRazorpaySDK *firstSDK = context.factory.instances.firstObject;
  RZPRazorpayPaymentDelegate *firstDelegate = firstSDK.paymentDelegate;

  [self dispatchOptions:@{ @"method" : @"netbanking", @"bank" : @"HDFC" }
                 target:busy
                context:context];
  XCTAssertEqualObjects(busy.error.code, @"E_BUSY");
  XCTAssertEqual(context.factory.instances.count, 1);

  [firstDelegate onPaymentSuccess:@"pay_first" andData:@{}];
  RZPRecordingSettlementTarget *next = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"netbanking", @"bank" : @"HDFC" }
                 target:next
                context:context];

  XCTAssertEqual(first.settlementCount, 1);
  XCTAssertEqual(context.factory.instances.count, 2);
  XCTAssertEqual(context.factory.instances.lastObject.authorizeCount, 1);
}

- (void)testSynchronousAuthorizeExceptionRejectsAndReleasesExactlyOnce
{
  RZPPaymentTestContext *context = [self context];
  context.factory.interactiveAuthorizeThrows = YES;

  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [self dispatchOptions:@{ @"method" : @"upi" } target:target context:context];

  XCTAssertEqualObjects(target.error.code, @"E_SDK");
  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertEqual(context.factory.instances.lastObject.closeCount, 1);
}

@end
