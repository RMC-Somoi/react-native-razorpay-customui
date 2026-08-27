#import "RZPNativeDataFilter.h"

#import <math.h>

static NSString *RZPCanonicalNativeDataKey(NSString *key)
{
  NSCharacterSet *allowed = NSCharacterSet.alphanumericCharacterSet;
  NSArray<NSString *> *parts = [[key lowercaseString] componentsSeparatedByCharactersInSet:
      allowed.invertedSet];
  return [parts componentsJoinedByString:@""];
}

static NSSet<NSString *> *RZPSafePublicNativeScalarKeys(void)
{
  static NSSet<NSString *> *keys;
  static dispatch_once_t onceToken;
  dispatch_once(&onceToken, ^{
    keys = [NSSet setWithArray:@[
      @"action", @"amount", @"available", @"bank", @"code", @"currency",
      @"eligible", @"errorcode", @"instrument", @"mandatetype", @"method",
      @"network", @"provider", @"reason", @"recurring",
      @"resent", @"source", @"status", @"success", @"type", @"wallet",
    ]];
  });
  return keys;
}

static NSSet<NSString *> *RZPSafePublicNativeContainerKeys(void)
{
  static NSSet<NSString *> *keys;
  static dispatch_once_t onceToken;
  dispatch_once(&onceToken, ^{
    keys = [NSSet setWithArray:@[ @"card", @"details", @"metadata" ]];
  });
  return keys;
}

static const NSUInteger RZPMaxNativeDataDepth = 16;

static NSDictionary<NSString *, id> *RZPFilterPublicNativeDictionary(
    NSDictionary *data,
    NSHashTable *visited,
    NSUInteger depth);

static id _Nullable RZPFilterPublicNativeContainer(id value,
                                                    NSHashTable *visited,
                                                    NSUInteger depth)
{
  if (depth > RZPMaxNativeDataDepth || [visited containsObject:value]) {
    return nil;
  }
  if ([value isKindOfClass:[NSDictionary class]]) {
    return RZPFilterPublicNativeDictionary(value, visited, depth);
  }
  if ([value isKindOfClass:[NSArray class]]) {
    [visited addObject:value];
    NSMutableArray *filtered = [NSMutableArray new];
    for (id item in (NSArray *)value) {
      if (![item isKindOfClass:[NSDictionary class]] &&
          ![item isKindOfClass:[NSArray class]]) {
        continue;
      }
      id safeItem = RZPFilterPublicNativeContainer(item, visited, depth + 1);
      if (safeItem != nil &&
          (![safeItem isKindOfClass:[NSDictionary class]] || [(NSDictionary *)safeItem count] > 0)) {
        [filtered addObject:safeItem];
      }
    }
    [visited removeObject:value];
    return filtered;
  }
  return nil;
}

static id _Nullable RZPFilterPublicNativeScalar(id value)
{
  if ([value isKindOfClass:[NSString class]] || value == NSNull.null) {
    return value;
  }
  if ([value isKindOfClass:[NSNumber class]] && isfinite([(NSNumber *)value doubleValue])) {
    return value;
  }
  return nil;
}

static NSDictionary<NSString *, id> *RZPFilterPublicNativeDictionary(
    NSDictionary *data,
    NSHashTable *visited,
    NSUInteger depth)
{
  if (depth > RZPMaxNativeDataDepth || [visited containsObject:data]) {
    return @{};
  }
  [visited addObject:data];
  NSMutableDictionary<NSString *, id> *filtered = [NSMutableDictionary new];
  NSSet<NSString *> *scalarKeys = RZPSafePublicNativeScalarKeys();
  NSSet<NSString *> *containerKeys = RZPSafePublicNativeContainerKeys();
  [data enumerateKeysAndObjectsUsingBlock:^(NSString *key, id value, BOOL *stop) {
    (void)stop;
    if (![key isKindOfClass:[NSString class]]) {
      return;
    }
    NSString *canonicalKey = RZPCanonicalNativeDataKey(key);
    id safeValue = [containerKeys containsObject:canonicalKey]
        ? RZPFilterPublicNativeContainer(value, visited, depth + 1)
        : ([scalarKeys containsObject:canonicalKey]
               ? RZPFilterPublicNativeScalar(value)
               : nil);
    if (safeValue != nil) {
      filtered[key] = safeValue;
    }
  }];
  [visited removeObject:data];
  return filtered;
}

NSDictionary<NSString *, id> *RZPFilterPublicNativeData(id data)
{
  @try {
    if (![data isKindOfClass:[NSDictionary class]]) {
      return @{};
    }
    NSHashTable *visited = [NSHashTable
        hashTableWithOptions:NSPointerFunctionsObjectPointerPersonality];
    return RZPFilterPublicNativeDictionary(data, visited, 0);
  } @catch (__unused NSException *exception) {
    return @{};
  }
}

NSString *RZPFirstNonEmptyString(id data,
                                 NSArray<NSString *> *aliases)
{
  @try {
    if (![data isKindOfClass:[NSDictionary class]]) {
      return nil;
    }
    for (NSString *alias in aliases) {
      id value = ((NSDictionary *)data)[alias];
      if ([value isKindOfClass:[NSString class]] &&
          [(NSString *)value
              stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet]
                  .length > 0) {
        return value;
      }
    }
  } @catch (__unused NSException *exception) {
    return nil;
  }
  return nil;
}

NSArray<NSString *> *RZPPaymentOrderIDAliases(void)
{
  return @[ @"razorpay_order_id", @"order_id", @"orderId" ];
}

NSArray<NSString *> *RZPPaymentSignatureAliases(void)
{
  return @[ @"razorpay_signature", @"signature" ];
}
