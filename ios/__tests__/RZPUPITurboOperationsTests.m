#import <XCTest/XCTest.h>

#import "../upiTurbo/RZPUPITurboOperations.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPRazorpayPaymentDelegate (UPITurboFixtures)
- (void)onPaymentSuccess:(id)paymentID andData:(id)response;
- (void)onPaymentError:(int32_t)code description:(id)description andData:(id)response;
@end

@interface RZPUPITurboOperationsTests : XCTestCase
@end

@implementation RZPUPITurboOperationsTests

- (NSDictionary<NSString *, id> *)JSONObjectFromTarget:(RZPRecordingSettlementTarget *)target
{
  NSData *data = [target.value dataUsingEncoding:NSUTF8StringEncoding];
  return [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
}

- (RZPWalletTestContext *)contextWithAdapter:(RZPFakeUPITurboAdapter *)adapter
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  [registry registerUPITurboAdapter:adapter];
  return RZPCreateWalletTestContext(registry);
}

- (NSString *)payload:(NSDictionary<NSString *, id> *)payload
{
  NSMutableDictionary *payloadWithKey = [payload mutableCopy];
  if (payloadWithKey[@"keyId"] == nil) {
    payloadWithKey[@"keyId"] = @"rzp_test_fixture";
  }
  NSData *data = [NSJSONSerialization dataWithJSONObject:payloadWithKey options:0 error:nil];
  return [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
}

- (NSString *)rawPayload:(NSDictionary<NSString *, id> *)payload
{
  NSData *data = [NSJSONSerialization dataWithJSONObject:payload options:0 error:nil];
  return [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
}

- (void)testTurboInitializeRequiredAndUpdateSessionUsesTransientToken
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  RZPRecordingSettlementTarget *invalid = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.accounts.v1"
                            payloadJson:[self payload:@{
                              @"action" : @"getLinked",
                              @"customerId" : @"cust",
                            }]
                                 target:invalid];
  XCTAssertEqualObjects(invalid.error.code, @"E_INVALID_STATE");

  RZPRecordingSettlementTarget *initialized = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{
                              @"sessionToken" : @"token_secret",
                              @"customerId" : @"cust",
                            }]
                                 target:initialized];
  XCTAssertEqualObjects([self JSONObjectFromTarget:initialized][@"success"], @YES);
  XCTAssertEqualObjects(adapter.lastToken, @"token_secret");

  RZPRecordingSettlementTarget *updated = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.updateSession.v1"
                            payloadJson:[self payload:@{
                              @"sessionToken" : @"token_next",
                            }]
                                 target:updated];
  XCTAssertEqualObjects([self JSONObjectFromTarget:updated][@"success"], @YES);
  XCTAssertEqualObjects(adapter.lastToken, @"token_next");
}

- (void)testTurboSemanticActionsForwardCleanActionDictionaries
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{
                              @"sessionToken" : @"token",
                            }]
                                 target:[RZPRecordingSettlementTarget new]];

  NSDictionary<NSString *, NSDictionary<NSString *, id> *> *operations = @{
    @"upiTurbo.accounts.v1" : @{
      @"action" : @"link",
      @"account" : @{ @"id" : @"account_1" },
      @"vpa" : @"secret@upi",
    },
    @"upiTurbo.balance.v1" : @{
      @"account" : @{ @"id" : @"account_1" },
      @"vpa" : @"secret@upi",
    },
    @"upiTurbo.pin.v1" : @{
      @"action" : @"change",
      @"account" : @{ @"id" : @"account_1" },
      @"vpa" : @"secret@upi",
    },
    @"upiTurbo.tpv.v1" : @{
      @"action" : @"configure",
      @"bankAccount" : @{ @"id" : @"bank_account_1" },
      @"vpa" : @"secret@upi",
    },
    @"upiTurbo.mandates.v1" : @{
      @"action" : @"create",
      @"requestBody" : @{ @"amount" : @"100" },
      @"vpa" : @"secret@upi",
    },
  };
  for (NSString *operation in operations) {
    RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
    [context.dispatcher dispatchOperation:operation
                              payloadJson:[self payload:operations[operation]]
                                   target:target];
    NSString *expectedAction = [operation isEqualToString:@"upiTurbo.balance.v1"]
        ? @"get"
        : operations[operation][@"action"];
    XCTAssertEqualObjects([self JSONObjectFromTarget:target][@"data"][@"action"], expectedAction);
    XCTAssertNil([self JSONObjectFromTarget:target][@"data"][@"payload"]);
    XCTAssertNil(adapter.lastPayload[@"keyId"]);
    XCTAssertNil(adapter.lastPayload[@"action"]);
  }
  XCTAssertEqual(adapter.actionCount, 5);
}

- (void)testTurboTransportCredentialsAreNotForwardedToPluginPayloads
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{
                              @"keyId" : @"rzp_test_fixture",
                              @"sessionToken" : @"token",
                              @"customerId" : @"cust",
                            }]
                                 target:[RZPRecordingSettlementTarget new]];

  XCTAssertEqualObjects(adapter.lastPayload[@"customerId"], @"cust");
  XCTAssertNil(adapter.lastPayload[@"keyId"]);
  XCTAssertNil(adapter.lastPayload[@"sessionToken"]);

  [context.dispatcher dispatchOperation:@"upiTurbo.accounts.v1"
                            payloadJson:[self payload:@{
                              @"keyId" : @"rzp_test_fixture",
                              @"action" : @"getLinked",
                            }]
                                 target:[RZPRecordingSettlementTarget new]];
  XCTAssertNil(adapter.lastPayload[@"keyId"]);
  XCTAssertNil(adapter.lastPayload[@"action"]);
}

- (void)testTurboRejectsConcurrentPendingCallAndTimeoutThenIgnoresLateCallback
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  adapter.holdNextCompletion = YES;
  __block dispatch_block_t timeout = nil;
  RZPWalletTestContext *context = RZPCreateWalletTestContextWithTimeout(adapter, &timeout);
  RZPRecordingSettlementTarget *first = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:first];
  RZPRecordingSettlementTarget *busy = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.updateSession.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"next" }]
                                 target:busy];
  timeout();
  adapter.pendingCompletion(@{ @"late" : @YES }, nil);

  XCTAssertEqualObjects(busy.error.code, @"E_BUSY");
  XCTAssertEqualObjects(first.error.code, @"E_SDK");
  XCTAssertEqual(first.settlementCount, 1);
}

- (void)testTimedOutCallbackCannotSettleOrInitializeNewInvocation
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  adapter.holdNextCompletion = YES;
  __block dispatch_block_t timeout = nil;
  RZPWalletTestContext *context = RZPCreateWalletTestContextWithTimeout(adapter, &timeout);
  RZPRecordingSettlementTarget *first = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"first" }]
                                 target:first];
  RZPPluginCompletion firstCompletion = adapter.pendingCompletion;
  dispatch_block_t firstTimeout = timeout;
  firstTimeout();

  adapter.holdNextCompletion = YES;
  RZPRecordingSettlementTarget *second = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"second" }]
                                 target:second];
  RZPPluginCompletion secondCompletion = adapter.pendingCompletion;
  firstCompletion(@{ @"success" : @YES }, nil);

  XCTAssertEqual(first.settlementCount, 1);
  XCTAssertEqual(second.settlementCount, 0);
  RZPRecordingSettlementTarget *busy = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.accounts.v1"
                            payloadJson:[self payload:@{ @"action" : @"getLinked" }]
                                 target:busy];
  XCTAssertEqualObjects(busy.error.code, @"E_BUSY");

  NSError *failure = [NSError errorWithDomain:@"fixture" code:1 userInfo:nil];
  secondCompletion(nil, failure);
  RZPRecordingSettlementTarget *notInitialized = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.accounts.v1"
                            payloadJson:[self payload:@{ @"action" : @"getLinked" }]
                                 target:notInitialized];
  XCTAssertEqualObjects(second.error.code, @"E_SDK");
  XCTAssertEqualObjects(notInitialized.error.code, @"E_INVALID_STATE");
}

- (void)testAdapterExceptionRejectsImmediatelyAndClearsMatchingPendingOperation
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  adapter.throwNextCall = YES;
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  RZPRecordingSettlementTarget *failed = [RZPRecordingSettlementTarget new];

  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"first" }]
                                 target:failed];

  XCTAssertEqualObjects(failed.error.code, @"E_SDK");
  XCTAssertEqual(failed.settlementCount, 1);
  RZPRecordingSettlementTarget *next = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"second" }]
                                 target:next];
  XCTAssertEqualObjects([self JSONObjectFromTarget:next][@"success"], @YES);
}

- (void)testTurboRejectsInvalidActionBeforeAdapterCall
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:[RZPRecordingSettlementTarget new]];
  RZPRecordingSettlementTarget *invalid = [RZPRecordingSettlementTarget new];

  [context.dispatcher dispatchOperation:@"upiTurbo.pin.v1"
                            payloadJson:[self payload:@{
                              @"action" : @"set",
                              @"account" : @{ @"id" : @"account_1" },
                            }]
                                 target:invalid];

  XCTAssertEqualObjects(invalid.error.code, @"E_INVALID_ARGUMENT");
  XCTAssertEqual(adapter.actionCount, 0);
}

- (void)testTurboRejectsMissingCanonicalRequiredFieldsBeforeAdapterCall
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:[RZPRecordingSettlementTarget new]];

  NSArray<NSDictionary<NSString *, id> *> *invalidCalls = @[
    @{
      @"operation" : @"upiTurbo.accounts.v1",
      @"payload" : @{ @"action" : @"link" },
    },
    @{
      @"operation" : @"upiTurbo.balance.v1",
      @"payload" : @{},
    },
    @{
      @"operation" : @"upiTurbo.pin.v1",
      @"payload" : @{ @"action" : @"reset" },
    },
    @{
      @"operation" : @"upiTurbo.tpv.v1",
      @"payload" : @{ @"action" : @"configure" },
    },
    @{
      @"operation" : @"upiTurbo.mandates.v1",
      @"payload" : @{ @"action" : @"create" },
    },
  ];

  for (NSDictionary<NSString *, id> *call in invalidCalls) {
    RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
    [context.dispatcher dispatchOperation:call[@"operation"]
                              payloadJson:[self payload:call[@"payload"]]
                                   target:target];
    XCTAssertEqualObjects(target.error.code, @"E_INVALID_ARGUMENT");
  }
  XCTAssertEqual(adapter.actionCount, 0);
}

- (void)testTurboRequiresNonBlankKeyForEveryHandler
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  NSArray<NSDictionary<NSString *, id> *> *calls = @[
    @{ @"operation" : @"upiTurbo.initialize.v1", @"payload" : @{ @"sessionToken" : @"token" } },
    @{ @"operation" : @"upiTurbo.updateSession.v1", @"payload" : @{ @"sessionToken" : @"token" } },
    @{ @"operation" : @"upiTurbo.accounts.v1", @"payload" : @{ @"action" : @"getLinked" } },
    @{ @"operation" : @"upiTurbo.balance.v1", @"payload" : @{ @"account" : @{} } },
    @{ @"operation" : @"upiTurbo.pin.v1", @"payload" : @{ @"action" : @"change", @"account" : @{} } },
    @{ @"operation" : @"upiTurbo.tpv.v1", @"payload" : @{ @"action" : @"configure", @"bankAccount" : @{} } },
    @{ @"operation" : @"upiTurbo.mandates.v1", @"payload" : @{ @"action" : @"create", @"requestBody" : @{} } },
    @{ @"operation" : @"upiTurbo.payments.submit.v1", @"payload" : @{ @"options" : @{} } },
    @{ @"operation" : @"upiTurbo.clear.v1", @"payload" : @{} },
    @{ @"operation" : @"upiTurbo.destroy.v1", @"payload" : @{} },
  ];

  for (NSDictionary *call in calls) {
    RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
    [context.dispatcher dispatchOperation:call[@"operation"]
                              payloadJson:[self rawPayload:call[@"payload"]]
                                   target:target];
    XCTAssertEqualObjects(target.error.code, @"E_INVALID_ARGUMENT", @"%@", call[@"operation"]);
  }
  XCTAssertEqual(adapter.actionCount, 0);
  XCTAssertEqual(adapter.clearCount, 0);
  XCTAssertEqual(adapter.destroySessionCount, 0);
}

- (void)testTurboRequiresDictionaryFieldsAndExactClearDestroyPayloads
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:[RZPRecordingSettlementTarget new]];
  NSArray<NSDictionary<NSString *, id> *> *invalidCalls = @[
    @{ @"operation" : @"upiTurbo.accounts.v1", @"payload" : @{ @"action" : @"link", @"account" : @"bad" } },
    @{ @"operation" : @"upiTurbo.balance.v1", @"payload" : @{ @"account" : @[] } },
    @{ @"operation" : @"upiTurbo.pin.v1", @"payload" : @{ @"action" : @"change", @"account" : @7 } },
    @{ @"operation" : @"upiTurbo.tpv.v1", @"payload" : @{ @"action" : @"configure", @"bankAccount" : @YES } },
    @{ @"operation" : @"upiTurbo.mandates.v1", @"payload" : @{ @"action" : @"create", @"requestBody" : @"bad" } },
    @{ @"operation" : @"upiTurbo.accounts.v1", @"payload" : @{ @"action" : @"linkWithUi", @"bankAccount" : @[] } },
    @{ @"operation" : @"upiTurbo.pin.v1", @"payload" : @{ @"action" : @"reset", @"account" : @{}, @"card" : @YES } },
    @{ @"operation" : @"upiTurbo.mandates.v1", @"payload" : @{ @"action" : @"manage", @"mandate" : NSNull.null } },
    @{ @"operation" : @"upiTurbo.clear.v1", @"payload" : @{ @"extra" : @YES } },
    @{ @"operation" : @"upiTurbo.destroy.v1", @"payload" : @{ @"extra" : @YES } },
  ];
  for (NSDictionary *call in invalidCalls) {
    RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
    [context.dispatcher dispatchOperation:call[@"operation"]
                              payloadJson:[self payload:call[@"payload"]]
                                   target:target];
    XCTAssertEqualObjects(target.error.code, @"E_INVALID_ARGUMENT", @"%@", call[@"operation"]);
  }
  XCTAssertEqual(adapter.actionCount, 0);
  XCTAssertEqual(adapter.clearCount, 0);
  XCTAssertEqual(adapter.destroySessionCount, 0);
}

- (void)testTurboRejectsBalanceActionAliasBeforeAdapterCall
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:[RZPRecordingSettlementTarget new]];
  RZPRecordingSettlementTarget *invalid = [RZPRecordingSettlementTarget new];

  [context.dispatcher dispatchOperation:@"upiTurbo.balance.v1"
                            payloadJson:[self payload:@{
                              @"action" : @"get",
                              @"account" : @{ @"id" : @"account_1" },
                            }]
                                 target:invalid];

  XCTAssertEqualObjects(invalid.error.code, @"E_INVALID_ARGUMENT");
  XCTAssertEqual(adapter.actionCount, 0);
}

- (void)testTurboPluginPaymentUsesInteractiveCoordinatorAndRedactsEnvelope
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:[RZPRecordingSettlementTarget new]];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.payments.submit.v1"
                            payloadJson:[self payload:@{
                              @"keyId" : @"rzp_test_fixture",
                              @"options" : @{ @"amount" : @"100" },
                            }]
                                 target:target];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  [SDK.paymentDelegate onPaymentSuccess:@"pay_turbo"
                                andData:@{
                                  @"vpa" : @"user@upi",
                                }];

  XCTAssertEqualObjects(SDK.externalPaymentEntities.firstObject, adapter.paymentPlugin);
  XCTAssertEqualObjects([self JSONObjectFromTarget:target][@"paymentId"], @"pay_turbo");
  XCTAssertNil([self JSONObjectFromTarget:target][@"data"][@"vpa"]);
}

- (void)testTurboMalformedPluginCompletionBecomesEmptyData
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  adapter.holdNextCompletion = YES;
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  RZPRecordingSettlementTarget *initialize = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:initialize];
  RZPPluginCompletion initializeCompletion = adapter.pendingCompletion;
  initializeCompletion(@"malformed", nil);

  adapter.holdNextCompletion = YES;
  RZPRecordingSettlementTarget *accounts = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.accounts.v1"
                            payloadJson:[self payload:@{ @"action" : @"getLinked" }]
                                 target:accounts];
  RZPPluginCompletion accountsCompletion = adapter.pendingCompletion;
  XCTAssertNoThrow(accountsCompletion(@[], nil));
  XCTAssertEqualObjects([self JSONObjectFromTarget:accounts][@"data"], @{});
}

- (void)testTurboReplacementRequiresFreshSessionAndUsesCurrentAdapter
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeUPITurboAdapter *first = [RZPFakeUPITurboAdapter new];
  RZPFakeUPITurboAdapter *replacement = [RZPFakeUPITurboAdapter new];
  [registry registerUPITurboAdapter:first];
  RZPWalletTestContext *context = RZPCreateWalletTestContext(registry);
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"first" }]
                                 target:[RZPRecordingSettlementTarget new]];
  [registry registerUPITurboAdapter:replacement];

  RZPRecordingSettlementTarget *staleSession = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.accounts.v1"
                            payloadJson:[self payload:@{ @"action" : @"getLinked" }]
                                 target:staleSession];
  XCTAssertEqualObjects(staleSession.error.code, @"E_INVALID_STATE");

  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"replacement" }]
                                 target:[RZPRecordingSettlementTarget new]];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.accounts.v1"
                            payloadJson:[self payload:@{ @"action" : @"getLinked" }]
                                 target:target];

  XCTAssertEqualObjects([self JSONObjectFromTarget:target][@"data"][@"action"], @"getLinked");
  XCTAssertEqual(first.destroyCount, 1);
  XCTAssertEqual(first.actionCount, 0);
  XCTAssertEqual(replacement.actionCount, 1);
}

- (void)testTurboClearDestroyAndRegistryInvalidateDestroyAdapter
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:[RZPRecordingSettlementTarget new]];

  RZPRecordingSettlementTarget *clear = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.clear.v1"
                            payloadJson:[self payload:@{}]
                                 target:clear];
  XCTAssertEqualObjects([self JSONObjectFromTarget:clear][@"success"], @YES);

  RZPRecordingSettlementTarget *afterClear = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.accounts.v1"
                            payloadJson:[self payload:@{ @"action" : @"getLinked" }]
                                 target:afterClear];
  XCTAssertEqualObjects(afterClear.error.code, @"E_INVALID_STATE");

  [context.registry invalidate];
  XCTAssertEqual(adapter.destroyCount, 1);
}

- (void)testTurboDestroyRejectsBusyAndDestroysOnlyAdapterSession
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  adapter.holdNextCompletion = YES;
  __block dispatch_block_t timeout = nil;
  RZPWalletTestContext *context = RZPCreateWalletTestContextWithTimeout(adapter, &timeout);
  RZPRecordingSettlementTarget *pending = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:pending];
  RZPRecordingSettlementTarget *busyClear = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.clear.v1"
                            payloadJson:[self payload:@{}]
                                 target:busyClear];
  XCTAssertEqualObjects(busyClear.error.code, @"E_BUSY");
  RZPRecordingSettlementTarget *busyDestroy = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.destroy.v1"
                            payloadJson:[self payload:@{}]
                                 target:busyDestroy];
  XCTAssertEqualObjects(busyDestroy.error.code, @"E_BUSY");
  timeout();

  RZPWalletTestContext *nextContext = [self contextWithAdapter:adapter];
  [nextContext.dispatcher dispatchOperation:@"upiTurbo.destroy.v1"
                                payloadJson:[self payload:@{}]
                                     target:[RZPRecordingSettlementTarget new]];
  XCTAssertEqual(adapter.destroySessionCount, 1);
  XCTAssertEqual(adapter.destroyCount, 0);
  XCTAssertNotNil([nextContext.registry upiTurboAdapter]);
}

- (void)testBridgeAInvalidationRejectsPendingWithoutDestroyingAppOwnedAdapterAndBridgeBUsesIt
{
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];
  adapter.holdNextCompletion = YES;
  RZPWalletTestContext *context = [self contextWithAdapter:adapter];
  RZPRecordingSettlementTarget *pending = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"token" }]
                                 target:pending];

  [context.upiTurboOperations invalidate];
  adapter.pendingCompletion(@{ @"success" : @YES }, nil);

  XCTAssertEqualObjects(pending.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(pending.settlementCount, 1);
  XCTAssertEqual(adapter.destroyCount, 0);
  XCTAssertEqualObjects([context.registry upiTurboAdapter], adapter);

  RZPWalletTestContext *bridgeB = RZPCreateWalletTestContext(context.registry);
  RZPRecordingSettlementTarget *initialized = [RZPRecordingSettlementTarget new];
  [bridgeB.dispatcher dispatchOperation:@"upiTurbo.initialize.v1"
                            payloadJson:[self payload:@{ @"sessionToken" : @"bridge-b" }]
                                 target:initialized];
  XCTAssertEqualObjects([self JSONObjectFromTarget:initialized][@"success"], @YES);
}

@end
