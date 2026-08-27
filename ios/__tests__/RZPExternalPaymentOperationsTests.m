#import <XCTest/XCTest.h>

#import "../external/RZPExternalPaymentOperations.h"
#import "../dispatch/RZPOperationDispatcher.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPRazorpayPaymentDelegate (ExternalPaymentFixtures)
- (void)onPaymentSuccess:(id)paymentID andData:(id)response;
@end

@interface RZPExternalPaymentOperationsTests : XCTestCase
@end

@implementation RZPExternalPaymentOperationsTests

- (NSDictionary<NSString *, id> *)JSONObjectFromTarget:(RZPRecordingSettlementTarget *)target
{
  NSData *data = [target.value dataUsingEncoding:NSUTF8StringEncoding];
  return [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
}

- (RZPWalletTestContext *)contextWithRegistry:(RZPNativePluginRegistry *)registry
{
  return RZPCreateWalletTestContext(registry);
}

- (NSString *)payloadWithEntityIDs:(NSArray<NSString *> *)entityIDs
{
  NSDictionary *payload = @{
    @"keyId" : @"rzp_test_fixture",
    @"options" : @{ @"amount" : @"100" },
    @"entityIds" : entityIDs,
  };
  NSData *data = [NSJSONSerialization dataWithJSONObject:payload options:0 error:nil];
  return [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
}

- (void)testExternalPaymentSelectsRegisteredIDsAndRedactsCompletion
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeExternalPaymentEntity *entity = [RZPFakeExternalPaymentEntity new];
  [registry registerExternalPaymentEntity:entity forID:@"upiTurbo"];
  RZPWalletTestContext *context = [self contextWithRegistry:registry];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [context.dispatcher dispatchOperation:@"externalPayments.submit.v1"
                            payloadJson:[self payloadWithEntityIDs:@[ @"upiTurbo" ]]
                                 target:target];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  [SDK.paymentDelegate onPaymentSuccess:@"pay_external"
                                andData:@{
                                  @"contact" : @"9000000000",
                                  @"method" : @"upi",
                                }];

  XCTAssertEqualObjects(SDK.externalPaymentEntities.firstObject, entity.plugin);
  NSDictionary *envelope = [self JSONObjectFromTarget:target];
  XCTAssertEqualObjects(envelope[@"paymentId"], @"pay_external");
  XCTAssertNil(envelope[@"data"][@"contact"]);
  XCTAssertEqual(SDK.closeCount, 1);
}

- (void)testExternalPaymentMissingIDRejectsUnavailableWithoutCreatingSDK
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPWalletTestContext *context = [self contextWithRegistry:registry];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [context.dispatcher dispatchOperation:@"externalPayments.submit.v1"
                            payloadJson:[self payloadWithEntityIDs:@[ @"missing" ]]
                                 target:target];

  XCTAssertEqualObjects(target.error.code, @"E_UNAVAILABLE");
  XCTAssertEqual(context.factory.instances.count, 0);
  XCTAssertFalse(context.coordinator.hasActiveOperation);
}

- (void)testExternalPaymentHandlesMalformedSuccessDataUsingCallbackID
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeExternalPaymentEntity *entity = [RZPFakeExternalPaymentEntity new];
  [registry registerExternalPaymentEntity:entity forID:@"entity"];
  RZPWalletTestContext *context = [self contextWithRegistry:registry];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"externalPayments.submit.v1"
                            payloadJson:[self payloadWithEntityIDs:@[ @"entity" ]]
                                 target:target];

  XCTAssertNoThrow([context.factory.instances.firstObject.paymentDelegate
      onPaymentSuccess:@"pay_external"
               andData:(id)@[]]);
  XCTAssertEqualObjects([self JSONObjectFromTarget:target],
                        (@{ @"paymentId" : @"pay_external", @"data" : @{} }));
}

- (void)testExternalPaymentReplacementDoesNotMutateActiveSDK
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeExternalPaymentEntity *first = [RZPFakeExternalPaymentEntity new];
  RZPFakeExternalPaymentEntity *replacement = [RZPFakeExternalPaymentEntity new];
  [registry registerExternalPaymentEntity:first forID:@"entity"];
  RZPWalletTestContext *context = [self contextWithRegistry:registry];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [context.dispatcher dispatchOperation:@"externalPayments.submit.v1"
                            payloadJson:[self payloadWithEntityIDs:@[ @"entity" ]]
                                 target:target];
  [registry registerExternalPaymentEntity:replacement forID:@"entity"];

  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  XCTAssertEqualObjects(SDK.externalPaymentEntities.firstObject, first.plugin);
  XCTAssertEqual(first.destroyCount, 1);
}

- (void)testBridgeAInvalidationDoesNotDestroyExternalEntityAndBridgeBUsesIt
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeExternalPaymentEntity *entity = [RZPFakeExternalPaymentEntity new];
  [registry registerExternalPaymentEntity:entity forID:@"entity"];
  RZPWalletTestContext *bridgeA = [self contextWithRegistry:registry];

  [bridgeA.externalPaymentOperations invalidate];

  XCTAssertEqual(entity.destroyCount, 0);
  RZPWalletTestContext *bridgeB = [self contextWithRegistry:registry];
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [bridgeB.dispatcher dispatchOperation:@"externalPayments.submit.v1"
                            payloadJson:[self payloadWithEntityIDs:@[ @"entity" ]]
                                 target:target];
  XCTAssertEqualObjects(bridgeB.factory.instances.firstObject.externalPaymentEntities.firstObject,
                        entity.plugin);
}

@end
