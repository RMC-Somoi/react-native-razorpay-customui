#import <XCTest/XCTest.h>

#import "../wallets/RZPWalletOperations.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPRazorpayPaymentDelegate (AmazonPayFixtures)
- (void)onPaymentSuccess:(id)paymentID andData:(id)response;
@end

@interface RZPAmazonPayOperationsTests : XCTestCase
@end

@implementation RZPAmazonPayOperationsTests

- (NSDictionary<NSString *, id> *)JSONObjectFromTarget:(RZPRecordingSettlementTarget *)target
{
  NSData *data = [target.value dataUsingEncoding:NSUTF8StringEncoding];
  return [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
}

- (NSString *)payload
{
  NSDictionary *payload = @{
    @"keyId" : @"rzp_test_fixture",
    @"options" : @{ @"amount" : @"100" },
  };
  NSData *data = [NSJSONSerialization dataWithJSONObject:payload options:0 error:nil];
  return [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
}

- (void)testAmazonPayUsesRegisteredAdapterAndPaymentDelegateEnvelope
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeAmazonPayAdapter *adapter = [RZPFakeAmazonPayAdapter new];
  [registry registerAmazonPayAdapter:adapter];
  RZPWalletTestContext *context = RZPCreateWalletTestContext(registry);
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [context.dispatcher dispatchOperation:@"wallets.payWithAmazonPay.v1"
                            payloadJson:[self payload]
                                 target:target];
  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  [SDK.paymentDelegate onPaymentSuccess:@"pay_amazon"
                                andData:@{ @"contact" : @"9000000000" }];

  XCTAssertEqualObjects(SDK.amazonPayPlugin, adapter.plugin);
  XCTAssertEqualObjects(SDK.authorizedOptions[@"amount"], @"100");
  XCTAssertEqualObjects([self JSONObjectFromTarget:target][@"paymentId"], @"pay_amazon");
  XCTAssertEqual(SDK.closeCount, 1);
}

- (void)testAmazonPayReplacementDoesNotMutateActiveSDK
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeAmazonPayAdapter *first = [RZPFakeAmazonPayAdapter new];
  RZPFakeAmazonPayAdapter *replacement = [RZPFakeAmazonPayAdapter new];
  [registry registerAmazonPayAdapter:first];
  RZPWalletTestContext *context = RZPCreateWalletTestContext(registry);
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];

  [context.dispatcher dispatchOperation:@"wallets.payWithAmazonPay.v1"
                            payloadJson:[self payload]
                                 target:target];
  [registry registerAmazonPayAdapter:replacement];

  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  XCTAssertEqualObjects(SDK.amazonPayPlugin, first.plugin);
  XCTAssertEqual(first.destroyCount, 1);
  XCTAssertEqual(replacement.destroyCount, 0);
}

- (void)testAmazonPayHandlesMalformedCallbackDataUsingValidPaymentID
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  [registry registerAmazonPayAdapter:[RZPFakeAmazonPayAdapter new]];
  RZPWalletTestContext *context = RZPCreateWalletTestContext(registry);
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"wallets.payWithAmazonPay.v1"
                            payloadJson:[self payload]
                                 target:target];

  XCTAssertNoThrow([context.factory.instances.firstObject.paymentDelegate
      onPaymentSuccess:@"pay_amazon"
               andData:NSNull.null]);
  XCTAssertEqualObjects([self JSONObjectFromTarget:target],
                        (@{ @"paymentId" : @"pay_amazon", @"data" : @{} }));
}

- (void)testBridgeUsesCurrentRegisteredAmazonPayAdapter
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeAmazonPayAdapter *first = [RZPFakeAmazonPayAdapter new];
  RZPFakeAmazonPayAdapter *replacement = [RZPFakeAmazonPayAdapter new];
  [registry registerAmazonPayAdapter:first];
  RZPWalletTestContext *context = RZPCreateWalletTestContext(registry);
  [registry registerAmazonPayAdapter:replacement];

  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [context.dispatcher dispatchOperation:@"wallets.payWithAmazonPay.v1"
                            payloadJson:[self payload]
                                 target:target];

  RZPFakeRazorpaySDK *SDK = context.factory.instances.firstObject;
  XCTAssertEqualObjects(SDK.amazonPayPlugin, replacement.plugin);
  XCTAssertEqual(first.destroyCount, 1);
}

- (void)testBridgeInvalidationDoesNotDestroyAppOwnedAmazonPayAdapter
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeAmazonPayAdapter *adapter = [RZPFakeAmazonPayAdapter new];
  [registry registerAmazonPayAdapter:adapter];
  RZPWalletTestContext *bridgeA = RZPCreateWalletTestContext(registry);

  [bridgeA.walletOperations invalidate];

  XCTAssertEqual(adapter.destroyCount, 0);
  RZPWalletTestContext *bridgeB = RZPCreateWalletTestContext(registry);
  RZPRecordingSettlementTarget *target = [RZPRecordingSettlementTarget new];
  [bridgeB.dispatcher dispatchOperation:@"wallets.payWithAmazonPay.v1"
                            payloadJson:[self payload]
                                 target:target];
  XCTAssertEqualObjects(bridgeB.factory.instances.firstObject.amazonPayPlugin, adapter.plugin);
}

@end
