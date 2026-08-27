#import <XCTest/XCTest.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../lifecycle/RZPInteractiveOperationCoordinator.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPOperationDispatcherTests : XCTestCase
@end

@implementation RZPOperationDispatcherTests

- (void)testDispatchesExactOperationWithObjectPayload
{
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  RZPOperationDispatcher *dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:@{
    @"sdk.getVersions.v1" : ^(NSDictionary<NSString *, id> *payload, RZPSettlement *settlement) {
      XCTAssertEqual(payload.count, 0);
      [settlement resolve:@"{\"android\":null,\"ios\":\"2.2.1\"}"];
    },
  }];

  [dispatcher dispatchOperation:@"sdk.getVersions.v1" payloadJson:@"{}" target:target];

  XCTAssertEqualObjects(target.value, @"{\"android\":null,\"ios\":\"2.2.1\"}");
  XCTAssertNil(target.error);
  XCTAssertEqual(target.settlementCount, 1);
}

- (void)testUnknownOperationRejectsBeforeParsingWithoutEchoingInput
{
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  RZPOperationDispatcher *dispatcher =
      [[RZPOperationDispatcher alloc] initWithHandlers:@{}];

  [dispatcher dispatchOperation:@"unknown.secret.v1"
                    payloadJson:@"not-json"
                         target:target];

  XCTAssertEqualObjects(target.error.code, @"E_NOT_IMPLEMENTED");
  XCTAssertEqualObjects(target.error.message, @"The iOS operation is not implemented.");
  XCTAssertFalse([target.error.message containsString:@"secret"]);
}

- (void)testMalformedAndNonObjectPayloadsRejectDeterministically
{
  RZPOperationDispatcher *dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:@{
    @"known.v1" : ^(__unused NSDictionary<NSString *, id> *payload,
                    __unused RZPSettlement *settlement) {},
  }];

  for (NSString *fixture in @[ @"{]", @"[]", @"null", @"true" ]) {
    RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
    [dispatcher dispatchOperation:@"known.v1" payloadJson:fixture target:target];
    XCTAssertEqualObjects(target.error.code, @"E_INVALID_ARGUMENT", @"fixture: %@", fixture);
    XCTAssertEqual(target.settlementCount, 1);
  }
}

- (void)testHandlerCanOnlySettleTargetOnce
{
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  RZPOperationDispatcher *dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:@{
    @"known.v1" : ^(__unused NSDictionary<NSString *, id> *payload, RZPSettlement *settlement) {
      [settlement resolve:@"first"];
      [settlement reject:[RZPNativeError errorWithCode:@"E_SDK" message:@"second"]];
      [settlement resolve:@"third"];
    },
  }];

  [dispatcher dispatchOperation:@"known.v1" payloadJson:@"{}" target:target];

  XCTAssertEqualObjects(target.value, @"first");
  XCTAssertNil(target.error);
  XCTAssertEqual(target.settlementCount, 1);
}

- (void)testSynchronousFailureIsRedacted
{
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  RZPOperationDispatcher *dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:@{
    @"known.v1" : ^(__unused NSDictionary<NSString *, id> *payload,
                    __unused RZPSettlement *settlement) {
      @throw [NSException exceptionWithName:@"Fixture"
                                     reason:@"card=4111111111111111 cvv=123"
                                   userInfo:nil];
    },
  }];

  [dispatcher dispatchOperation:@"known.v1" payloadJson:@"{}" target:target];

  XCTAssertEqualObjects(target.error.code, @"E_SDK");
  XCTAssertEqualObjects(target.error.message, @"The iOS SDK operation failed.");
  XCTAssertFalse([target.error.message containsString:@"4111111111111111"]);
}

- (void)testRejectsRecursiveKeySecretShapedFieldsBeforeCallingHandler
{
  NSArray<NSString *> *fixtures = @[
    @"{\"key_secret\":\"value\"}",
    @"{\"keySecret\":\"value\"}",
    @"{\"razorpay-key secret\":\"value\"}",
    @"{\"outer\":{\"secret_key\":\"value\"}}",
    @"{\"outer\":[{\"MERCHANT KEY SECRET\":\"value\"}]}",
  ];
  __block NSUInteger handlerCount = 0;
  RZPOperationDispatcher *dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:@{
    @"known.v1" : ^(__unused NSDictionary<NSString *, id> *payload,
                    __unused RZPSettlement *settlement) {
      handlerCount += 1;
    },
  }];

  for (NSString *fixture in fixtures) {
    RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
    [dispatcher dispatchOperation:@"known.v1" payloadJson:fixture target:target];
    XCTAssertEqualObjects(target.error.code, @"E_INVALID_ARGUMENT", @"fixture: %@", fixture);
    XCTAssertEqualObjects(target.error.message, @"The operation payload is invalid.");
    XCTAssertEqual(target.settlementCount, 1);
  }
  XCTAssertEqual(handlerCount, 0);
}

- (void)testAllowsKeyIDAndBenignSecretaryFields
{
  __block NSUInteger handlerCount = 0;
  RZPOperationDispatcher *dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:@{
    @"known.v1" : ^(NSDictionary<NSString *, id> *payload, RZPSettlement *settlement) {
      handlerCount += 1;
      XCTAssertEqualObjects(payload[@"keyId"], @"rzp_test_fixture");
      [settlement resolve:@"{}"];
    },
  }];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"known.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_fixture\",\"secretary\":\"allowed\"}"
                         target:target];

  XCTAssertEqual(handlerCount, 1);
  XCTAssertEqualObjects(target.value, @"{}");
}

- (void)testInteractiveHandlerClaimsDispatchersExistingSettlement
{
  __block RZPSettlement *handledSettlement = nil;
  __block NSUInteger cleanupCount = 0;
  RZPInteractiveOperationCoordinator *coordinator =
      [[RZPInteractiveOperationCoordinator alloc] initWithTerminalCleanup:^{
        cleanupCount += 1;
      }];
  RZPOperationDispatcher *dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:@{
    @"payments.submit.v1" : ^(__unused NSDictionary<NSString *, id> *payload,
                              RZPSettlement *settlement) {
      handledSettlement = settlement;
      XCTAssertTrue([coordinator claimSettlement:settlement]);
    },
  }];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [dispatcher dispatchOperation:@"payments.submit.v1" payloadJson:@"{}" target:target];

  XCTAssertNotNil(handledSettlement);
  XCTAssertTrue(coordinator.hasActiveOperation);
  [handledSettlement resolve:@"callback-fixture"];
  XCTAssertEqual(target.settlementCount, 1);
  XCTAssertEqual(cleanupCount, 1);
}

@end
