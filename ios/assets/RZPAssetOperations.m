#import "RZPAssetOperations.h"
#import "../dispatch/RZPRequestReader.h"

typedef NSURL *_Nullable (^RZPAssetURLProvider)(id<RZPRazorpaySDK> SDK, NSString *name);

static NSString *const RZPBankLogoOperation = @"assets.getBankLogo.v1";
static NSString *const RZPWalletLogoOperation = @"assets.getWalletLogo.v1";
static NSString *const RZPWalletSquareLogoOperation = @"assets.getWalletSquareLogo.v1";

static RZPNativeError *RZPAssetsInvalidPayloadError(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPAssetsSDKFailure(void)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:@"Razorpay could not return the asset URL."];
}

static NSString *_Nullable RZPAssetsSerializeURL(NSURL *_Nullable URL)
{
  NSDictionary *envelope = @{ @"url" : URL.absoluteString ?: NSNull.null };
  if (![NSJSONSerialization isValidJSONObject:envelope]) {
    return nil;
  }
  NSError *error = nil;
  NSData *data = [NSJSONSerialization dataWithJSONObject:envelope options:0 error:&error];
  if (data == nil || error != nil) {
    return nil;
  }
  return [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
}

@interface RZPAssetOperations ()

@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;

@end

@implementation RZPAssetOperations

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
{
  self = [super init];
  if (self != nil) {
    _SDKOwner = SDKOwner;
  }
  return self;
}

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers
{
  RZPAssetOperations *operations = self;
  return @{
    RZPBankLogoOperation : ^(NSDictionary<NSString *, id> *payload,
                             RZPSettlement *settlement) {
      [operations getAsset:payload
                settlement:settlement
                      field:@"bankCode"
                   provider:^NSURL *(id<RZPRazorpaySDK> SDK, NSString *name) {
                     return [SDK bankLogoURLForCode:name];
                   }];
    },
    RZPWalletLogoOperation : ^(NSDictionary<NSString *, id> *payload,
                               RZPSettlement *settlement) {
      [operations getAsset:payload
                settlement:settlement
                      field:@"walletName"
                   provider:^NSURL *(id<RZPRazorpaySDK> SDK, NSString *name) {
                     return [SDK walletLogoURLForName:name];
                   }];
    },
    RZPWalletSquareLogoOperation : ^(NSDictionary<NSString *, id> *payload,
                                     RZPSettlement *settlement) {
      [operations getAsset:payload
                settlement:settlement
                      field:@"walletName"
                   provider:^NSURL *(id<RZPRazorpaySDK> SDK, NSString *name) {
                     return [SDK walletSquareLogoURLForName:name];
                   }];
    },
  };
}

- (void)getAsset:(NSDictionary<NSString *, id> *)payload
      settlement:(RZPSettlement *)settlement
            field:(NSString *)field
         provider:(RZPAssetURLProvider)provider
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSString *name = RZPRequestRequiredNonBlankString(payload, field);
  if (keyID == nil || name == nil) {
    [settlement reject:RZPAssetsInvalidPayloadError()];
    return;
  }

  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireNonInteractiveSDKWithKeyID:keyID
                                                                      error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPAssetsSDKFailure()];
    return;
  }

  @try {
    NSString *json = RZPAssetsSerializeURL(provider(SDK, name));
    if (json == nil) {
      [settlement reject:RZPAssetsSDKFailure()];
    } else {
      [settlement resolve:json];
    }
  } @catch (__unused NSException *exception) {
    [settlement reject:RZPAssetsSDKFailure()];
  } @finally {
    @try {
      [SDK close];
    } @catch (__unused NSException *exception) {
    }
  }
}

@end
