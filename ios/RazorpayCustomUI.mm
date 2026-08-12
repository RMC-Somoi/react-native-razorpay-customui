#import "RazorpayCustomUI.h"

static NSString *const RZPNotImplemented = @"E_NOT_IMPLEMENTED";
static NSString *const RZPIOSSDKVersion = @"2.1.5";

@implementation RazorpayCustomUI

- (void)invoke:(NSString *)operation
   payloadJson:(NSString *)payloadJson
       resolve:(RCTPromiseResolveBlock)resolve
        reject:(RCTPromiseRejectBlock)reject
{
  if ([operation isEqualToString:@"sdk.getVersions.v1"]) {
    resolve([NSString stringWithFormat:@"{\"android\":null,\"ios\":\"%@\"}", RZPIOSSDKVersion]);
    return;
  }

  NSString *message = [NSString stringWithFormat:@"iOS operation '%@' is not implemented yet.", operation];
  reject(RZPNotImplemented, message, nil);
}

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params
{
  return std::make_shared<facebook::react::NativeRazorpayCustomUISpecJSI>(params);
}

+ (NSString *)moduleName
{
  return @"RazorpayCustomUI";
}

@end
