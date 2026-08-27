#import "RZPOperationDispatcher.h"

static NSString *RZPCanonicalDispatchKey(NSString *key)
{
  NSCharacterSet *allowed = NSCharacterSet.alphanumericCharacterSet;
  NSArray<NSString *> *parts = [[key lowercaseString] componentsSeparatedByCharactersInSet:
      allowed.invertedSet];
  return [parts componentsJoinedByString:@""];
}

static BOOL RZPContainsKeySecretShapedField(id value)
{
  if ([value isKindOfClass:[NSDictionary class]]) {
    for (id key in (NSDictionary *)value) {
      if (![key isKindOfClass:[NSString class]]) {
        return YES;
      }
      NSString *canonicalKey = RZPCanonicalDispatchKey(key);
      if ([canonicalKey hasSuffix:@"keysecret"] ||
          [canonicalKey hasSuffix:@"secretkey"] ||
          RZPContainsKeySecretShapedField(((NSDictionary *)value)[key])) {
        return YES;
      }
    }
    return NO;
  }
  if ([value isKindOfClass:[NSArray class]]) {
    for (id item in (NSArray *)value) {
      if (RZPContainsKeySecretShapedField(item)) {
        return YES;
      }
    }
  }
  return NO;
}

@interface RZPOperationDispatcher ()

@property (nonatomic, copy) NSDictionary<NSString *, RZPOperationHandler> *handlers;

@end

@implementation RZPOperationDispatcher

- (instancetype)initWithHandlers:(NSDictionary<NSString *, RZPOperationHandler> *)handlers
{
  self = [super init];
  if (self != nil) {
    _handlers = [handlers copy];
  }
  return self;
}

- (void)dispatchOperation:(NSString *)operation
              payloadJson:(NSString *)payloadJson
                   target:(id<RZPSettlementTarget>)target
{
  RZPSettlement *settlement = [RZPSettlement onceWithTarget:target];
  RZPOperationHandler handler = self.handlers[operation];
  if (handler == nil) {
    [settlement reject:[RZPNativeError errorWithCode:@"E_NOT_IMPLEMENTED"
                                             message:@"The iOS operation is not implemented."]];
    return;
  }

  NSData *data = [payloadJson dataUsingEncoding:NSUTF8StringEncoding];
  NSError *parseError = nil;
  id payload = data == nil ? nil : [NSJSONSerialization JSONObjectWithData:data
                                                                   options:0
                                                                     error:&parseError];
  if (parseError != nil || ![payload isKindOfClass:[NSDictionary class]]) {
    [settlement reject:[RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                                             message:@"The operation payload must be one valid JSON object."]];
    return;
  }
  if (RZPContainsKeySecretShapedField(payload)) {
    [settlement reject:[RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                                             message:@"The operation payload is invalid."]];
    return;
  }

  @try {
    handler(payload, settlement);
  } @catch (__unused NSException *exception) {
    [settlement reject:[RZPNativeError errorWithCode:@"E_SDK"
                                             message:@"The iOS SDK operation failed."]];
  }
}

@end
