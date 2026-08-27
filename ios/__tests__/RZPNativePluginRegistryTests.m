#import <XCTest/XCTest.h>

#import "../plugins/RZPNativePluginRegistry.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPNativePluginRegistryTests : XCTestCase
@end

@implementation RZPNativePluginRegistryTests

- (void)testReplacementAndUnregistrationDestroyUPITurboAdaptersExactlyOnce
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeUPITurboAdapter *first = [RZPFakeUPITurboAdapter new];
  RZPFakeUPITurboAdapter *replacement = [RZPFakeUPITurboAdapter new];

  [registry registerUPITurboAdapter:first];
  [registry registerUPITurboAdapter:replacement];
  [registry unregisterUPITurboAdapter];
  [registry unregisterUPITurboAdapter];

  XCTAssertEqual(first.destroyCount, 1);
  XCTAssertEqual(replacement.destroyCount, 1);
  XCTAssertNil([registry upiTurboAdapter]);
}

- (void)testReregisteringSameAdapterDoesNotDestroyIt
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeUPITurboAdapter *adapter = [RZPFakeUPITurboAdapter new];

  [registry registerUPITurboAdapter:adapter];
  [registry registerUPITurboAdapter:adapter];

  XCTAssertEqual(adapter.destroyCount, 0);
  XCTAssertEqualObjects([registry upiTurboAdapter], adapter);
}

- (void)testExternalEntityReplacementAndUnregistrationOwnDestruction
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeExternalPaymentEntity *first = [RZPFakeExternalPaymentEntity new];
  RZPFakeExternalPaymentEntity *replacement = [RZPFakeExternalPaymentEntity new];

  [registry registerExternalPaymentEntity:first forID:@"entity"];
  [registry registerExternalPaymentEntity:replacement forID:@"entity"];
  [registry unregisterExternalPaymentEntityForID:@"entity"];

  XCTAssertEqual(first.destroyCount, 1);
  XCTAssertEqual(replacement.destroyCount, 1);
  XCTAssertNil([registry externalPaymentEntityForID:@"entity"]);
}

- (void)testExternalEntitySharedAcrossIDsIsDestroyedAfterLastUnregistration
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeExternalPaymentEntity *entity = [RZPFakeExternalPaymentEntity new];

  [registry registerExternalPaymentEntity:entity forID:@"first"];
  [registry registerExternalPaymentEntity:entity forID:@"second"];
  [registry unregisterExternalPaymentEntityForID:@"first"];
  XCTAssertEqual(entity.destroyCount, 0);
  [registry unregisterExternalPaymentEntityForID:@"second"];
  XCTAssertEqual(entity.destroyCount, 1);
}

- (void)testAmazonPayReplacementAndRegistryInvalidationDestroyEachOwnerOnce
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  RZPFakeAmazonPayAdapter *first = [RZPFakeAmazonPayAdapter new];
  RZPFakeAmazonPayAdapter *replacement = [RZPFakeAmazonPayAdapter new];

  [registry registerAmazonPayAdapter:first];
  [registry registerAmazonPayAdapter:replacement];
  [registry invalidate];
  [registry invalidate];

  XCTAssertEqual(first.destroyCount, 1);
  XCTAssertEqual(replacement.destroyCount, 1);
}

@end
