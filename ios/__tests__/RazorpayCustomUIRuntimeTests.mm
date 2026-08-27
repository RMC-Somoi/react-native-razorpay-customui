#import <XCTest/XCTest.h>

#import "../RazorpayCustomUI.h"
#import "../lifecycle/RZPInteractiveOperationCoordinator.h"
#import "../lifecycle/RZPRazorpaySDKOwner.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RazorpayCustomUI (RuntimeTesting)
+ (BOOL)requiresMainQueueSetup;
- (dispatch_queue_t)methodQueue;
- (instancetype)initWithPresenterProvider:(RZPPresenterProvider)presenterProvider
                                   factory:(id<RZPRazorpaySDKFactory>)factory
                        notificationCenter:(NSNotificationCenter *)notificationCenter;
@end

@interface RazorpayCustomUIRuntimeTests : XCTestCase
@end

@implementation RazorpayCustomUIRuntimeTests

- (void)testModuleDeclaresAndEnforcesMainQueueBoundary
{
  RazorpayCustomUI *module = [RazorpayCustomUI new];
  XCTAssertTrue([RazorpayCustomUI requiresMainQueueSetup]);
  XCTAssertEqual(module.methodQueue, dispatch_get_main_queue());

  XCTestExpectation *resolved = [self expectationWithDescription:@"resolved on main queue"];
  dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
    [module invoke:@"sdk.getVersions.v1"
        payloadJson:@"{}"
            resolve:^(id value) {
              XCTAssertTrue(NSThread.isMainThread);
              XCTAssertTrue([value containsString:@"\"ios\":\"2.2.1\""]);
              [resolved fulfill];
            }
             reject:^(__unused NSString *code,
                      __unused NSString *message,
                      __unused NSError *error) {
               XCTFail(@"Expected sdk.getVersions.v1 to resolve.");
               [resolved fulfill];
             }];
  });

  [self waitForExpectationsWithTimeout:2 handler:nil];
  [module invalidate];
}

- (void)testHostWindowLossThroughModuleRejectsAndReleasesOnce
{
  UIViewController *presenter = [UIViewController new];
  UIWindow *window = [[UIWindow alloc] initWithFrame:UIScreen.mainScreen.bounds];
  window.rootViewController = presenter;
  window.hidden = NO;
  (void)presenter.view;
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  NSNotificationCenter *notificationCenter = [NSNotificationCenter new];
  RazorpayCustomUI *module = [[RazorpayCustomUI alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:factory
      notificationCenter:notificationCenter];
  RZPRazorpaySDKOwner *owner = [module valueForKey:@"SDKOwner"];
  RZPInteractiveOperationCoordinator *coordinator =
      [module valueForKey:@"interactiveOperations"];
  RZPRazorpayPaymentDelegate *delegate = [[RZPRazorpayPaymentDelegate alloc]
      initWithTarget:[RZPFakePaymentCallbackTarget new]];
  WKWebView *webView = [WKWebView new];
  [owner acquireInteractiveSDKWithKeyID:@"rzp_test_fixture"
                               delegate:delegate
                                webView:webView
                                  error:nil];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  XCTAssertTrue([coordinator claimSettlement:[RZPSettlement onceWithTarget:target]]);

  [notificationCenter postNotificationName:UIWindowDidBecomeHiddenNotification
                                     object:window];
  [notificationCenter postNotificationName:UIWindowDidBecomeHiddenNotification
                                     object:window];

  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;
  XCTAssertEqualObjects(target.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertNil(SDK.paymentDelegate);
  XCTAssertNil(SDK.webView);
  XCTAssertNil([owner valueForKey:@"paymentDelegate"]);
  XCTAssertNil([owner valueForKey:@"webView"]);
  [module invalidate];
}

- (void)testOffMainInvalidationRejectsActiveAndFutureWorkWhenCloseThrows
{
  UIViewController *presenter = [UIViewController new];
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RazorpayCustomUI *module = [[RazorpayCustomUI alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:factory
      notificationCenter:[NSNotificationCenter new]];
  RZPRazorpaySDKOwner *owner = [module valueForKey:@"SDKOwner"];
  RZPInteractiveOperationCoordinator *coordinator =
      [module valueForKey:@"interactiveOperations"];
  RZPRazorpayPaymentDelegate *delegate = [[RZPRazorpayPaymentDelegate alloc]
      initWithTarget:[RZPFakePaymentCallbackTarget new]];
  [owner acquireInteractiveSDKWithKeyID:@"rzp_test_fixture"
                               delegate:delegate
                                webView:[WKWebView new]
                                  error:nil];
  factory.instances.firstObject.throwOnClose = YES;
  RZPRecordingSettlementTarget *activeTarget = [RZPRecordingSettlementTarget new];
  XCTAssertTrue([coordinator
      claimSettlement:[RZPSettlement onceWithTarget:activeTarget]]);
  XCTestExpectation *invalidated = [self expectationWithDescription:@"invalidated"];

  dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
    [module invalidate];
    [invalidated fulfill];
  });
  [self waitForExpectationsWithTimeout:2 handler:nil];

  XCTAssertEqualObjects(activeTarget.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(activeTarget.settlementCount, 1);
  XCTAssertEqual(factory.instances.firstObject.closeCount, 1);
  RZPRecordingSettlementTarget *futureTarget = [RZPRecordingSettlementTarget new];
  XCTAssertFalse([coordinator
      claimSettlement:[RZPSettlement onceWithTarget:futureTarget]]);
  XCTAssertEqualObjects(futureTarget.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(futureTarget.settlementCount, 1);
}

@end
