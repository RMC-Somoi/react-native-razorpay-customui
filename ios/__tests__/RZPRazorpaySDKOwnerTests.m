#import <XCTest/XCTest.h>

#import "../lifecycle/RZPRazorpaySDKOwner.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPRazorpaySDKOwnerTests : XCTestCase
@end

@implementation RZPRazorpaySDKOwnerTests

- (RZPRazorpayPaymentDelegate *)delegate
{
  return [[RZPRazorpayPaymentDelegate alloc]
      initWithTarget:[RZPFakePaymentCallbackTarget new]];
}

- (void)testMissingPresenterRejectsInteractiveAcquisitionDeterministically
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return nil;
      }
      factory:factory];
  RZPNativeError *error = nil;

  id<RZPRazorpaySDK> SDK = [owner acquireInteractiveSDKWithKeyID:@"rzp_test_fixture"
                                                        delegate:[self delegate]
                                                         webView:[WKWebView new]
                                                           error:&error];

  XCTAssertNil(SDK);
  XCTAssertEqualObjects(error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(factory.instances.count, 0);
}

- (void)testNonInteractiveAcquisitionNeedsNoUIAndIsIndependentFromInteractiveSDK
{
  UIViewController *presenter = [UIViewController new];
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:factory];
  RZPRazorpayPaymentDelegate *delegate = [self delegate];
  WKWebView *webView = [WKWebView new];

  id<RZPRazorpaySDK> interactive =
      [owner acquireInteractiveSDKWithKeyID:@"rzp_test_interactive"
                                   delegate:delegate
                                    webView:webView
                                      error:nil];
  id<RZPRazorpaySDK> nonInteractive =
      [owner acquireNonInteractiveSDKWithKeyID:@"rzp_test_discovery" error:nil];

  XCTAssertNotEqual(interactive, nonInteractive);
  XCTAssertEqual(factory.instances.count, 2);
  XCTAssertEqualObjects(factory.instances.firstObject.keyID, @"rzp_test_interactive");
  XCTAssertEqualObjects(factory.instances.lastObject.keyID, @"rzp_test_discovery");
  XCTAssertTrue(factory.instances.firstObject.isInteractive);
  XCTAssertFalse(factory.instances.lastObject.isInteractive);
  XCTAssertEqual(factory.instances.firstObject.paymentDelegate, delegate);
  XCTAssertEqual(factory.instances.firstObject.webView, webView);
  XCTAssertNil(factory.instances.lastObject.paymentDelegate);
  XCTAssertNil(factory.instances.lastObject.webView);
}

- (void)testNonInteractiveAcquisitionDoesNotRequirePresenter
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return nil;
      }
      factory:factory];

  id<RZPRazorpaySDK> SDK =
      [owner acquireNonInteractiveSDKWithKeyID:@"rzp_test_discovery" error:nil];

  XCTAssertNotNil(SDK);
  XCTAssertEqual(factory.instances.count, 1);
  XCTAssertFalse(factory.instances.firstObject.isInteractive);
}

- (void)testSDKAcquisitionAssertsOffMainAccess
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return nil;
      }
      factory:factory];
  XCTestExpectation *finished = [self expectationWithDescription:@"off-main assertion"];
  __block NSException *caughtException = nil;

  dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
    @try {
      [owner acquireNonInteractiveSDKWithKeyID:@"rzp_test_off_main" error:nil];
    } @catch (NSException *exception) {
      caughtException = exception;
    }
    [finished fulfill];
  });
  [self waitForExpectationsWithTimeout:2 handler:nil];

  XCTAssertEqualObjects(caughtException.name, NSInternalInconsistencyException);
  XCTAssertEqual(factory.instances.count, 0);
}

- (void)testSecondInteractiveAcquisitionIsBusyAndDoesNotRetargetActiveSDK
{
  UIViewController *presenter = [UIViewController new];
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:factory];
  RZPRazorpayPaymentDelegate *delegate = [self delegate];
  WKWebView *webView = [WKWebView new];
  [owner acquireInteractiveSDKWithKeyID:@"rzp_test_first"
                               delegate:delegate
                                webView:webView
                                  error:nil];
  RZPNativeError *error = nil;

  id<RZPRazorpaySDK> second =
      [owner acquireInteractiveSDKWithKeyID:@"rzp_test_second"
                                   delegate:delegate
                                    webView:webView
                                      error:&error];

  XCTAssertNil(second);
  XCTAssertEqualObjects(error.code, @"E_BUSY");
  XCTAssertEqual(factory.instances.count, 1);
  XCTAssertEqualObjects(factory.instances.firstObject.keyID, @"rzp_test_first");
  XCTAssertEqual(factory.instances.firstObject.closeCount, 0);
}

- (void)testReleaseClosesSDKAndDropsDelegateAndWebView
{
  UIViewController *presenter = [UIViewController new];
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:factory];
  [owner acquireInteractiveSDKWithKeyID:@"rzp_test_fixture"
                               delegate:[self delegate]
                                webView:[WKWebView new]
                                  error:nil];
  RZPFakeRazorpaySDK *SDK = factory.instances.firstObject;

  [owner releaseInteractiveSDK];

  XCTAssertEqual(SDK.closeCount, 1);
  XCTAssertNil(SDK.paymentDelegate);
  XCTAssertNil(SDK.webView);
}

- (void)testInvalidationDropsReferencesEvenWhenSDKCloseThrows
{
  UIViewController *presenter = [UIViewController new];
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:factory];
  RZPRazorpayPaymentDelegate *delegate = [self delegate];
  WKWebView *webView = [WKWebView new];
  [owner acquireInteractiveSDKWithKeyID:@"rzp_test_fixture"
                               delegate:delegate
                                webView:webView
                                  error:nil];
  factory.instances.firstObject.throwOnClose = YES;

  XCTAssertNoThrow([owner invalidate]);

  RZPNativeError *interactiveError = nil;
  XCTAssertNil([owner acquireInteractiveSDKWithKeyID:@"rzp_test_after_invalidation"
                                             delegate:delegate
                                              webView:webView
                                                error:&interactiveError]);
  XCTAssertEqualObjects(interactiveError.code, @"E_UNAVAILABLE");
  RZPNativeError *nonInteractiveError = nil;
  XCTAssertNil([owner acquireNonInteractiveSDKWithKeyID:@"rzp_test_after_invalidation"
                                                  error:&nonInteractiveError]);
  XCTAssertEqualObjects(nonInteractiveError.code, @"E_UNAVAILABLE");
  XCTAssertEqual(factory.instances.count, 1);
}

@end
