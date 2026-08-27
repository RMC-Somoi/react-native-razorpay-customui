#import <XCTest/XCTest.h>

#import "../lifecycle/RZPInteractiveOperationCoordinator.h"
#import "../lifecycle/RZPRazorpaySDKOwner.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPBlockSettlementTarget : NSObject <RZPSettlementTarget>
@property (nonatomic, copy) void (^onResolve)(void);
@end

@implementation RZPBlockSettlementTarget

- (void)resolve:(__unused NSString *)value
{
  self.onResolve();
}

- (void)reject:(__unused RZPNativeError *)error
{
}

@end

@interface RZPInteractiveOperationCoordinatorTests : XCTestCase
@end

@implementation RZPInteractiveOperationCoordinatorTests

- (void)testRejectsConcurrentOperationAndAllowsReuseAfterTerminalCallback
{
  __block NSUInteger cleanupCount = 0;
  RZPInteractiveOperationCoordinator *coordinator =
      [[RZPInteractiveOperationCoordinator alloc] initWithTerminalCleanup:^{
        cleanupCount += 1;
      }];
  RZPRecordingSettlementTarget *firstTarget = [RZPRecordingSettlementTarget new];
  RZPRecordingSettlementTarget *busyTarget = [RZPRecordingSettlementTarget new];
  RZPSettlement *first = [RZPSettlement onceWithTarget:firstTarget];
  RZPSettlement *busy = [RZPSettlement onceWithTarget:busyTarget];

  XCTAssertTrue([coordinator claimSettlement:first]);
  XCTAssertFalse([coordinator claimSettlement:busy]);
  XCTAssertEqualObjects(busyTarget.error.code, @"E_BUSY");
  XCTAssertEqual(cleanupCount, 0);

  [first resolve:@"callback-fixture"];
  XCTAssertFalse(coordinator.hasActiveOperation);
  XCTAssertEqual(cleanupCount, 1);

  RZPRecordingSettlementTarget *nextTarget = [RZPRecordingSettlementTarget new];
  XCTAssertTrue([coordinator claimSettlement:[RZPSettlement onceWithTarget:nextTarget]]);
}

- (void)testDuplicateTerminalCallbacksSettleAndCleanUpOnce
{
  __block NSUInteger cleanupCount = 0;
  RZPInteractiveOperationCoordinator *coordinator =
      [[RZPInteractiveOperationCoordinator alloc] initWithTerminalCleanup:^{
        cleanupCount += 1;
      }];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  RZPSettlement *settlement = [RZPSettlement onceWithTarget:target];
  XCTAssertTrue([coordinator claimSettlement:settlement]);

  [settlement reject:[RZPNativeError errorWithCode:@"E_PAYMENT_FAILED" message:@"failed"]];
  [settlement resolve:@"late-success-fixture"];

  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertEqual(cleanupCount, 1);
}

- (void)testHostDisappearanceRejectsAndCleansUpActiveOperation
{
  __block NSUInteger cleanupCount = 0;
  RZPInteractiveOperationCoordinator *coordinator =
      [[RZPInteractiveOperationCoordinator alloc] initWithTerminalCleanup:^{
        cleanupCount += 1;
      }];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  XCTAssertTrue([coordinator claimSettlement:[RZPSettlement onceWithTarget:target]]);

  [coordinator hostDidDisappear];
  [coordinator hostDidDisappear];

  XCTAssertEqualObjects(target.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertEqual(cleanupCount, 1);
  XCTAssertFalse(coordinator.hasActiveOperation);
}

- (void)testInvalidationRejectsActiveAndFutureOperations
{
  __block NSUInteger cleanupCount = 0;
  RZPInteractiveOperationCoordinator *coordinator =
      [[RZPInteractiveOperationCoordinator alloc] initWithTerminalCleanup:^{
        cleanupCount += 1;
      }];
  RZPRecordingSettlementTarget *activeTarget = [RZPRecordingSettlementTarget new];
  XCTAssertTrue([coordinator
      claimSettlement:[RZPSettlement onceWithTarget:activeTarget]]);

  [coordinator invalidate];
  [coordinator invalidate];

  XCTAssertEqualObjects(activeTarget.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(activeTarget.settlementCount, 1);
  XCTAssertEqual(cleanupCount, 1);

  RZPRecordingSettlementTarget *futureTarget = [RZPRecordingSettlementTarget new];
  XCTAssertFalse([coordinator
      claimSettlement:[RZPSettlement onceWithTarget:futureTarget]]);
  XCTAssertEqualObjects(futureTarget.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(futureTarget.settlementCount, 1);
  XCTAssertEqual(cleanupCount, 1);
}

- (void)testStaleTerminalCleanupCannotReleaseOrClearNewOperation
{
  UIViewController *presenter = [UIViewController new];
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:factory];
  RZPInteractiveOperationCoordinator *coordinator =
      [[RZPInteractiveOperationCoordinator alloc] initWithTerminalCleanup:^{
        [owner releaseInteractiveSDK];
      }];
  RZPFakePaymentCallbackTarget *callbackTarget = [RZPFakePaymentCallbackTarget new];
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:callbackTarget];
  [owner acquireInteractiveSDKWithKeyID:@"rzp_test_old"
                               delegate:delegate
                                webView:[WKWebView new]
                                  error:nil];
  RZPFakeRazorpaySDK *oldSDK = factory.instances.firstObject;

  RZPRecordingSettlementTarget *newTarget = [RZPRecordingSettlementTarget new];
  RZPSettlement *newSettlement = [RZPSettlement onceWithTarget:newTarget];
  RZPBlockSettlementTarget *oldTarget = [RZPBlockSettlementTarget new];
  oldTarget.onResolve = ^{
    [coordinator hostDidDisappear];
    XCTAssertTrue([coordinator claimSettlement:newSettlement]);
    [owner acquireInteractiveSDKWithKeyID:@"rzp_test_new"
                                 delegate:delegate
                                  webView:[WKWebView new]
                                    error:nil];
  };
  RZPSettlement *oldSettlement = [RZPSettlement onceWithTarget:oldTarget];
  XCTAssertTrue([coordinator claimSettlement:oldSettlement]);

  [oldSettlement resolve:@"old-terminal-callback"];

  RZPFakeRazorpaySDK *newSDK = factory.instances.lastObject;
  XCTAssertEqual(oldSDK.closeCount, 1);
  XCTAssertEqual(newSDK.closeCount, 0);
  XCTAssertTrue(coordinator.hasActiveOperation);
  XCTAssertEqual(newTarget.settlementCount, 0);
}

@end
