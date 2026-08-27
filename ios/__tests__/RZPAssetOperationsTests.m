#import <XCTest/XCTest.h>

#import "../assets/RZPAssetOperations.h"
#import "../dispatch/RZPOperationDispatcher.h"
#import "Fixtures/RZPFoundationFakes.h"

@interface RZPAssetOperationsTests : XCTestCase
@end

@implementation RZPAssetOperationsTests

- (NSDictionary<NSString *, id> *)JSONObjectFromTarget:(RZPRecordingSettlementTarget *)target
{
  NSData *data = [target.value dataUsingEncoding:NSUTF8StringEncoding];
  return [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
}

- (RZPOperationDispatcher *)dispatcherWithFactory:(RZPFakeRazorpaySDKFactory *)factory
{
  RZPRazorpaySDKOwner *owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return nil;
      }
      factory:factory];
  RZPAssetOperations *operations = [[RZPAssetOperations alloc] initWithSDKOwner:owner];
  return [[RZPOperationDispatcher alloc] initWithHandlers:operations.handlers];
}

- (void)testAssetOperationsReturnURLOrNullAndCloseSDK
{
  RZPFakeRazorpaySDKFactory *factory = [RZPFakeRazorpaySDKFactory new];
  factory.nonInteractiveBankLogoURL = [NSURL URLWithString:@"https://cdn.example/hdfc.png"];
  factory.nonInteractiveWalletLogoURL = [NSURL URLWithString:@"https://cdn.example/payzapp.png"];
  RZPOperationDispatcher *dispatcher = [self dispatcherWithFactory:factory];

  RZPRecordingSettlementTarget *bank = [RZPRecordingSettlementTarget new];
  [dispatcher dispatchOperation:@"assets.getBankLogo.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"bankCode\":\"HDFC\"}"
                         target:bank];
  XCTAssertEqualObjects([self JSONObjectFromTarget:bank][@"url"], @"https://cdn.example/hdfc.png");
  XCTAssertEqualObjects(factory.instances.firstObject.lastBankLogoCode, @"HDFC");

  RZPRecordingSettlementTarget *wallet = [RZPRecordingSettlementTarget new];
  [dispatcher dispatchOperation:@"assets.getWalletLogo.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"walletName\":\"payzapp\"}"
                         target:wallet];
  XCTAssertEqualObjects([self JSONObjectFromTarget:wallet][@"url"], @"https://cdn.example/payzapp.png");

  RZPRecordingSettlementTarget *square = [RZPRecordingSettlementTarget new];
  [dispatcher dispatchOperation:@"assets.getWalletSquareLogo.v1"
                    payloadJson:@"{\"keyId\":\"rzp_test_key\",\"walletName\":\"unknown\"}"
                         target:square];
  XCTAssertEqual([self JSONObjectFromTarget:square][@"url"], NSNull.null);
  XCTAssertEqual(factory.instances.count, 3);
  XCTAssertEqual(factory.instances.lastObject.closeCount, 1);
}

@end
